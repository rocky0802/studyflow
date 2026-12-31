package com.studyflow.attachment.service.impl;
import com.studyflow.logging.*;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.attachment.entity.Attachment;
import com.studyflow.attachment.mapper.AttachmentMapper;
import com.studyflow.attachment.parser.DocumentProcessor;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.attachment.storage.AttachmentStorage;
import com.studyflow.attachment.vo.AttachmentVO;
import com.studyflow.common.*;
import com.studyflow.model.adapter.ImageAdapter.Upload;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@Service
public class AttachmentServiceImpl implements AttachmentService {
  private final AttachmentMapper mapper;
  private final AttachmentStorage storage;
  private final DocumentProcessor parser;
  private final TransactionTemplate tx;
  private final int ttl;
  public record TranscriptReady(long user,String id) {}
  private final org.springframework.context.ApplicationEventPublisher events;
  private final Semaphore uploads=new Semaphore(6);
  private final ThreadPoolExecutor pool=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24));
  public AttachmentServiceImpl(AttachmentMapper mapper,AttachmentStorage storage,DocumentProcessor parser,TransactionTemplate tx,
      @Value("${studyflow.attachments.ttl-hours}") int ttl,org.springframework.context.ApplicationEventPublisher events) {
    this.events=events;
    this.mapper=mapper;this.storage=storage;this.parser=parser;this.tx=tx;this.ttl=Math.max(1,ttl);
  }
  public AttachmentStorage.Limits limits() { return storage.limits; }
  public AttachmentVO upload(long user,String name,InputStream input) {
    if(!uploads.tryAcquire()) throw new ApiException(429,"UPLOAD_BUSY","上传服务繁忙，请稍后重试");
    Attachment a;
    try { a=storage.save(user,name,input); } finally { uploads.release(); }
    try { mapper.insert(a); } catch(RuntimeException ex) { storage.remove(a);throw ex; }
    Events.info("attachment","stored","fileId",a.id,"kind",a.fileExtension);
    if(a.parseStatus.equals("UPLOADED")) {
      try { pool.execute(Trace.wrap(()->parse(a))); }
      catch(RejectedExecutionException ex) { Events.warn("worker","parse_rejected",ex,"fileId",a.id);mapper.status(user,a.id,"FAILED","解析队列繁忙，请稍后重试"); }
    }
    return AttachmentVO.of(a);
  }
  private void parse(Attachment a) {
    long start=System.nanoTime();
    Events.info("worker","parse_started","fileId",a.id);
    try {
      mapper.status(a.userId,a.id,"PARSING",null);
      var result=parser.parse(storage.path(a),a.fileExtension);
      tx.executeWithoutResult(s->{
        if(mapper.lock(a.userId,a.id)==null) return;
        for(int i=0;i<result.chunks().size();i++) mapper.chunk(a.id,i,result.chunks().get(i));
        mapper.status(a.userId,a.id,"READY",result.notice());
      });
      Events.info("worker","parsed","fileId",a.id,"count",result.chunks().size(),"ms",Events.ms(start));
    } catch(Exception ex) { Events.error("worker","parse_failed",ex,"fileId",a.id,"ms",Events.ms(start));mapper.status(a.userId,a.id,"FAILED",ex instanceof ApiException?ex.getMessage():"解析失败，请重新上传"); }
  }
  private Attachment owned(long user,String id) {
    if(id==null || !id.matches("[0-9a-f-]{36}")) throw ApiException.missing();
    var a=mapper.selectOne(Wrappers.<Attachment>query().eq("user_id",user).eq("id",id));
    if(a==null) throw ApiException.missing();return a;
  }
  public AttachmentVO get(long user,String id) { return AttachmentVO.of(owned(user,id)); }
  public Attachment lockForReference(long user,String id) {
    var row=mapper.lock(user,id);
    if(row==null) throw ApiException.missing();
    return row;
  }
  public List<AttachmentVO> recent(long user,int offset) {
    if(offset<0 || offset>1000000) throw ApiException.invalid("分页超出范围");
    return mapper.selectList(Wrappers.<Attachment>query().eq("user_id",user).eq("parse_status","READY")
        .orderByDesc("created_at","id").last("LIMIT 30 OFFSET "+offset)).stream().map(AttachmentVO::of).toList();
  }
  public List<Recording> recordings(long user,int page) {
    if(page<1 || page>365) throw ApiException.invalid("分页超出范围");
    return mapper.selectList(Wrappers.<Attachment>query().select("id","original_filename","parse_status","created_at")
        .eq("user_id",user).likeRight("mime_type","audio/").orderByDesc("created_at","id").last("LIMIT 10 OFFSET "+((page-1)*10)))
        .stream().map(a->new Recording(a.id,a.originalFilename,a.parseStatus,a.createdAt)).toList();
  }
  public String extracted(long user,String id) { return String.join("",mapper.chunks(owned(user,id).id)); }
  public byte[] page(long user,String id,int number) {
    var a=owned(user,id);
    if(!a.fileExtension.equals("pdf")) throw ApiException.invalid("仅 PDF 支持按页提取");
    return parser.page(storage.path(a),number);
  }
  public File download(long user,String id) {
    var a=owned(user,id);var path=storage.path(a);
    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) throw ApiException.missing();
    return new File(path,AttachmentVO.of(a));
  }
  private static boolean canBind(Attachment file) {
    return "READY".equals(file.parseStatus) || AttachmentStorage.downloadableOnly(file);
  }
  public List<Attachment> ready(long user,List<String> ids) {
    if(ids==null || ids.isEmpty()) return List.of();
    if(ids.size()>limits().count() || new HashSet<>(ids).size()!=ids.size()) throw ApiException.invalid("附件过多或重复");
    var files=ids.stream().map(id->owned(user,id)).toList();
    if(files.stream().anyMatch(a->a.parseStatus.equals("AUDIO_PENDING"))) throw ApiException.invalid("请先选择转录模型处理音频");
    if(!files.stream().allMatch(AttachmentServiceImpl::canBind)) throw ApiException.invalid("请等待附件处理完成或移除失败的附件");
    if(files.stream().filter(Attachment::image).mapToLong(a->a.fileSize).sum()>32L*1024*1024) throw ApiException.invalid("本次模型请求的图片合计不能超过 32 MB");
    return files;
  }
  public List<AttachmentVO> linked(long user,String message) { return mapper.linked(user,message).stream().map(AttachmentVO::of).toList(); }
  public void bind(long user,String message,List<Attachment> files) {
    int i=0;
    for(var a:files) {
      var row=mapper.lock(user,a.id);
      if(row==null || !canBind(row)) throw ApiException.missing();
      mapper.bind(message,a.id,i++);
    }
  }
  public void remove(long user,String id) {
    var file=tx.execute(s->{
      var a=mapper.lock(user,id);if(a==null) throw ApiException.missing();
      if(mapper.referencesTo(id)>0) throw new ApiException(409,"ATTACHMENT_LINKED","历史消息或知识库正在使用该附件");
      mapper.deleteById(a.id);return a;
    });
    if(file!=null) storage.remove(file);
  }
  public void registerOutputs(long user,String conversation,String task,List<Attachment> outputs) {
    String message=mapper.answer(conversation,task);
    if(message==null) throw ApiException.missing();
    outputs.forEach(a->mapper.insert(a));
    bind(user,message,outputs);
  }
  public void releaseOutput(long user,String id) {
    try { remove(user,id); }
    catch(ApiException ex) {
      if(ex.status()==409) return;
      if(ex.status()!=404) throw ex;
      // Image tasks created before V16 have no attachment row.
      var legacy=new Attachment();legacy.userId=user;legacy.generatedImage=true;legacy.storageKey=id;storage.remove(legacy);
    }
  }
  @Scheduled(initialDelay=900000,fixedDelay=900000) public void cleanup() {
    Trace.independent(this::removeExpired).run();
  }
  private void removeExpired() {
    for(var row:mapper.expired(Instant.now().minus(Duration.ofHours(ttl)))) {
      try { remove(row.userId,row.id); } catch(ApiException ignored) { /* Claimed or removed concurrently. */ }
    }
  }
  @PreDestroy public void shutdown() { pool.shutdownNow(); }
  public Upload image(Attachment a) {
    if(!a.image()) throw ApiException.invalid("需要图片附件");
    try {
      byte[] bytes=Files.readAllBytes(storage.path(a));var decoded=ImageDecoder.readChat(new ByteArrayInputStream(bytes));
      var image=decoded.image();String mime=decoded.mime();
      if(mime.equals("image/gif")) {
        var png=new ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",png);bytes=png.toByteArray();mime="image/png";
        if(bytes.length>storage.limits.image()) throw ApiException.invalid("GIF 首帧过大，请压缩图片");
      }
      return new Upload(bytes,mime,image.getWidth(),image.getHeight(),image.getColorModel().hasAlpha());
    } catch(IOException e) { var error=ApiException.missing();error.initCause(e);throw error; }
  }
  public void transcript(long user,String id,String text) {
    tx.executeWithoutResult(s->{
      var a=mapper.lock(user,id);
      if(a==null || !a.audio() || !a.parseStatus.equals("AUDIO_PENDING")) throw ApiException.invalid("音频已处理或不可用");
      if(text.isBlank() || text.length()>32000) throw ApiException.invalid("转录为空或过长，请拆分音频");
      for(int i=0,n=0;i<text.length();n++) {
        int end=Math.min(i+1200,text.length());if(Character.isHighSurrogate(text.charAt(end-1))) end--;
        if(end<=i) throw ApiException.invalid("音频文本编码异常");
        mapper.chunk(id,n,text.substring(i,end));i=end;
      }
      mapper.status(user,id,"READY","已转录");
    });
    events.publishEvent(new TranscriptReady(user,id));
  }
  public String context(List<Attachment> files,String question,int bytes) {
    var docs=files.stream().filter(a->!a.image()).toList();if(docs.isEmpty()) return "";
    int per=Math.min(bytes,48000)/docs.size();
    if(per<160) throw ApiException.invalid("上下文不足，请减少附件、缩短问题或调整模型输出上限");
    var terms=new LinkedHashSet<String>();
    for(var word:question.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
      if(terms.size()>=48) break;
      if(word.length()>1 && word.length()<48) terms.add(word);
      for(int i=0;i+1<word.length() && terms.size()<48;i++) terms.add(word.substring(i,i+2));
    }
    StringBuilder result=new StringBuilder();
    for(var doc:docs) {
      if(AttachmentStorage.downloadableOnly(doc)) {
        result.append("\n[附件类型：").append(doc.fileExtension).append("，不支持解析，未提供文件内容，不可推断其内容。]\n");
        continue;
      }
      var parts=mapper.chunks(doc.id);
      if(parts.isEmpty()) throw ApiException.invalid(doc.audio()?"请先选择语音转录模型处理音频":"附件没有可读取的正文，请重新上传");
      String header="\n[附件摘录："+doc.originalFilename+"]\n";
      int remaining=per-header.getBytes(StandardCharsets.UTF_8).length;
      if(remaining<48) throw ApiException.invalid("附件名称过长或模型上下文不足");
      result.append(header);
      String full=String.join("",parts);
      if(full.getBytes(StandardCharsets.UTF_8).length<=remaining){result.append(full);continue;}
      record Part(int index,int score) {}
      var rank=new ArrayList<Part>();
      for(int i=0;i<parts.size();i++) {
        String text=parts.get(i).toLowerCase(Locale.ROOT);
        rank.add(new Part(i,(int)terms.stream().filter(text::contains).count()));
      }
      rank.sort(Comparator.comparingInt(Part::score).reversed());
      for(var part:rank) {
        var data=(parts.get(part.index())+"\n").getBytes(StandardCharsets.UTF_8);
        int n=Math.min(data.length,remaining);
        while(n<data.length && n>0 && (data[n]&192)==128) n--;
        result.append(new String(data,0,n,StandardCharsets.UTF_8));remaining-=n;
        if(remaining<4) break;
      }
    }
    return result.toString();
  }
}
