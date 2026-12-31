package com.studyflow.knowledge.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.attachment.vo.AttachmentVO;
import com.studyflow.common.ApiException;
import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.entity.*;
import com.studyflow.knowledge.mapper.*;
import com.studyflow.knowledge.rag.QdrantStore;
import com.studyflow.knowledge.service.KnowledgeService;
import com.studyflow.knowledge.vo.KnowledgeViews.*;
import com.studyflow.model.adapter.RetrievalAdapter;
import com.studyflow.model.enums.ModelProtocolEnum;
import com.studyflow.model.service.ModelService;
import com.studyflow.logging.Events;
import com.studyflow.notes.NoteService;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
public class KnowledgeServiceImpl implements KnowledgeService {
  private final KnowledgeMapper bases;
  private final DocumentMapper docs;
  private final ChunkMapper chunks;
  private final AttachmentService files;
  private final ModelService models;
  private final RetrievalAdapter vectors;
  private final QdrantStore store;
  private final NoteService notes;
  private final TransactionTemplate transactions;
  @org.springframework.beans.factory.annotation.Value("${KNOWLEDGE_QUOTA_BYTES:1073741824}") private long quota;
  public KnowledgeServiceImpl(KnowledgeMapper bases,DocumentMapper docs,ChunkMapper chunks,AttachmentService files,ModelService models,RetrievalAdapter vectors,QdrantStore store,NoteService notes,TransactionTemplate transactions) {
    this.store=store;this.notes=notes;this.transactions=transactions;
    this.bases=bases;this.docs=docs;this.chunks=chunks;this.files=files;this.models=models;this.vectors=vectors;
  }
  private static String uuid() { return UUID.randomUUID().toString(); }
  private static String limit(int page,int size) {
    if(page<1 || page>100000 || size<1 || size>100) throw ApiException.invalid("分页超出范围");
    return " LIMIT "+size+" OFFSET "+((page-1)*size);
  }
  private static <T> T required(T value) { if(value==null) throw ApiException.missing();return value; }
  private static String value(String v,String fallback) { return v==null?Objects.toString(fallback,""):v.strip(); }
  private KnowledgeBase owned(long user,String id) {
    return required(bases.selectOne(Wrappers.<KnowledgeBase>lambdaQuery().eq(KnowledgeBase::getUserId,user).eq(KnowledgeBase::getId,id)));
  }
  private KnowledgeDocument doc(long user,String id) {
    return required(docs.selectOne(Wrappers.<KnowledgeDocument>lambdaQuery().eq(KnowledgeDocument::getUserId,user).eq(KnowledgeDocument::getId,id)));
  }
  private Base view(KnowledgeBase b) { return Base.of(b,bases.stats(b.userId,b.id)); }
  public Stats stats(long user) { return bases.stats(user,null); }
  public Base get(long user,String id) { return view(owned(user,id)); }
  public List<AttachmentVO> attachments(long user,int offset) { return files.recent(user,offset); }
  public Page<Base> list(long user,String keyword,String category,String sort,int page,int size) {
    var q=Wrappers.<KnowledgeBase>query().eq("user_id",user).eq(!category.isBlank()&&!category.equals("all"),"category",category);
    if(!keyword.isBlank()) q.and(w->w.like("name",keyword).or().like("description",keyword).or().like("tags",keyword));
    long total=bases.selectCount(q);
    var order=switch(sort) {
      case "documents" -> "(SELECT COUNT(*) FROM knowledge_document d WHERE d.knowledge_base_id=knowledge_base.id)";
      case "created" -> "created_at";
      default -> "updated_at";
    };
    q.last("ORDER BY pinned DESC,"+order+" DESC,id DESC"+limit(page,size));
    var rows=bases.selectList(q);
    var counts=new HashMap<String,Stats>();
    if(!rows.isEmpty()) for(var c:bases.counts(user,rows.stream().map(KnowledgeBase::getId).toList()))
      counts.put(c.id(),new Stats(0,c.documents(),0,c.ready(),c.bytes()));
    var empty=new Stats(0,0,0,0,0);
    return new Page<>(rows.stream().map(b->Base.of(b,counts.getOrDefault(b.id,empty))).toList(),total,page,size);
  }
  @Transactional public Base save(long user,String id,Settings s) {
    var b=id==null?new KnowledgeBase():required(bases.lock(user,id));
    if(id==null) {
      b.id=uuid();b.userId=user;b.createdAt=Instant.now();b.category="专业学习";b.icon="book";b.tags="";
      b.chunkSize=512;b.chunkOverlap=64;b.topK=5;b.strategy="VECTOR";b.splitStrategy="STRUCTURE";
    }
    boolean rebuild=id!=null && (s.embeddingModelId()!=null&&!s.embeddingModelId().equals(b.embeddingModelId)
        || s.chunkSize()!=null&&s.chunkSize()!=b.chunkSize || s.chunkOverlap()!=null&&s.chunkOverlap()!=b.chunkOverlap
        || s.splitStrategy()!=null&&!s.splitStrategy().equals(b.splitStrategy));
    b.name=value(s.name(),b.name);if(b.name.isEmpty()) throw ApiException.invalid("请输入知识库名称");
    b.description=value(s.description(),b.description);b.icon=value(s.icon(),b.icon);b.category=value(s.category(),b.category);
    if(s.tags()!=null) b.tags=String.join("\n",s.tags().stream().map(t->t.strip().replaceAll("[\\r\\n]"," ")).distinct().toList());
    if(s.pinned()!=null) b.pinned=s.pinned();
    // Bind defaults once. Changing preferences must never mix vectors from different models.
    var defaults=id==null?models.preferences(user):null;
    b.embeddingModelId=value(s.embeddingModelId(),id==null?defaults.embedding():b.embeddingModelId);
    b.rerankModelId=value(s.rerankModelId(),id==null?defaults.rerank():b.rerankModelId);
    b.chatModelId=value(s.chatModelId(),b.chatModelId);
    if(!b.embeddingModelId.isBlank() && (id==null||s.embeddingModelId()!=null)) vectors.target(user,b.embeddingModelId,ModelProtocolEnum.OPENAI_EMBEDDINGS);
    if(!b.rerankModelId.isBlank() && (id==null||s.rerankModelId()!=null)) vectors.target(user,b.rerankModelId,ModelProtocolEnum.RERANK);
    if(!b.chatModelId.isBlank() && s.chatModelId()!=null) models.available(user,b.chatModelId);
    if(s.chunkSize()!=null) b.chunkSize=s.chunkSize();if(s.chunkOverlap()!=null) b.chunkOverlap=s.chunkOverlap();
    if(b.chunkOverlap>b.chunkSize/2) throw ApiException.invalid("重叠不能超过分块大小的一半");
    if(s.topK()!=null) b.topK=s.topK();if(s.topK()!=null || s.similarityThreshold()!=null) b.similarityThreshold=s.similarityThreshold();
    b.strategy=value(s.strategy(),b.strategy);b.splitStrategy=value(s.splitStrategy(),b.splitStrategy);b.updatedAt=Instant.now();
    if(id==null) bases.insert(b);else bases.updateById(b);
    if(rebuild) all(user,b.id,false);
    return view(b);
  }
  @Transactional public void remove(long user,String id) {
    required(bases.lock(user,id));all(user,id,true);
    bases.delete(Wrappers.<KnowledgeBase>lambdaQuery().eq(KnowledgeBase::getUserId,user).eq(KnowledgeBase::getId,id));
  }
  @Transactional public void rebuild(long user,String id) {
    required(bases.lock(user,id));
    if(docs.exists(Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("knowledge_base_id",id)
        .and(q->q.eq("status","QUEUED").or().isNotNull("lease_until")))) throw new ApiException(409,"JOB_ACTIVE","已有任务正在处理，请稍后再试");
    all(user,id,false);
  }
  private void all(long user,String base,boolean deleting) {
    String after="",batch=uuid();
    while(true) {
      var ids=docs.ids(user,base,after);if(ids.isEmpty()) return;
      for(String id:ids) {
        var d=required(docs.lock(user,id));
        if(deleting) retire(d);else { d.batchId=batch;reset(d,"QUEUED"); }
      }
      after=ids.get(ids.size()-1);
    }
  }
  public Document importNote(long user,String base,String id) {
    owned(user,base);
    var note=notes.get(user,id);String content=Objects.toString(note.get("content"),"");
    if(content.isBlank() || note.get("deletedAt")!=null) throw ApiException.invalid("请先恢复笔记或填写正文");
    var file=files.upload(user,"note.md",new java.io.ByteArrayInputStream(content.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    try {
      return transactions.execute(tx->attach(user,base,new Import(file.id(),note.get("title")+".md","NOTE",id,null)));
    } catch(RuntimeException e) { files.remove(user,file.id());throw e; }
  }
  @Transactional public Document importOcr(long user,String base,String id) {
    required(bases.lockOwner(user));required(bases.lock(user,base));
    var source=required(docs.lock(user,id));
    if(!"OCR".equals(source.sourceType) || !source.parsed || source.extractedText==null || source.extractedText.isBlank())
      throw ApiException.invalid("请选择已完成解析的 OCR 资料");
    return register(user,base,new Import(source.attachmentId,source.name,"OCR",id,
        source.mimeType.startsWith("image/")?source.extractedText:null),null);
  }
  @Transactional public Document attach(long user,String base,Import r) {
    required(bases.lockOwner(user));
    required(bases.lock(user,base));
    return register(user,base,r,null);
  }
  @Transactional public List<Document> batch(long user,String base,Batch request) {
    required(bases.lockOwner(user));
    required(bases.lock(user,base));
    if(request.attachmentIds().size()>files.limits().count()) throw ApiException.invalid("超过单批资料上限");
    String batch=uuid();var result=new ArrayList<Document>();
    for(String id:request.attachmentIds().stream().sorted().toList()) {
      var added=register(user,base,new Import(id,null,"FILE",null,null),batch);
      if(added!=null) result.add(added);
    }
    return result;
  }
  private Document register(long user,String base,Import r,String batch) {
    var a=files.lockForReference(user,r.attachmentId());
    if("UNSUPPORTED".equals(a.parseStatus)) throw ApiException.invalid("该附件仅供下载，无法导入知识库");
    if(a.audio()&&!a.parseStatus.equals("READY")) throw ApiException.invalid("请先完成音频转录");
    if(r.extractedText()!=null && !a.image()) throw ApiException.invalid("识别文本只适用于来源图片");
    var d=new KnowledgeDocument();d.id=uuid();d.userId=user;d.knowledgeBaseId=base;d.attachmentId=a.id;
    d.name=value(r.name(),a.originalFilename);if(d.name.isBlank()) throw ApiException.invalid("资料名称不能为空");
    d.fileType=a.fileExtension;d.fileSize=a.fileSize;d.mimeType=a.mimeType;d.contentHash=a.sha256;
    d.sourceType=value(r.sourceType(),"FILE");d.sourceId=r.sourceId();d.extractedText=r.extractedText();d.batchId=batch;
    d.createdAt=d.updatedAt=Instant.now();d.indexVersion=uuid();d.status="QUEUED";
    if(docs.exists(Wrappers.<KnowledgeDocument>query().eq("knowledge_base_id",base).eq("content_hash",a.sha256))) {
      if(batch!=null) return null;
      throw new ApiException(409,"DUPLICATE_DOCUMENT","此知识库已包含相同内容");
    }
    if(d.fileSize>quota-stats(user).totalStorageBytes()) throw new ApiException(409,"KNOWLEDGE_QUOTA","知识库容量不足，请先移除不需要的资料");
    docs.insert(d);bases.touch(user,base);
    Events.info("worker","document_queued","documentId",d.id);
    return Document.of(d);
  }
  public Page<Document> documents(long user,String base,String keyword,String type,String status,int page,int size) {
    owned(user,base);
    var q=Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("knowledge_base_id",base).eq(!type.isBlank(),"file_type",type)
        .eq(!status.isBlank(),"status",status).like(!keyword.isBlank(),"name",keyword);
    long total=docs.selectCount(q);q.orderByDesc("created_at","id").last(limit(page,size));
    return new Page<>(docs.selectList(q).stream().map(Document::of).toList(),total,page,size);
  }
  public Document document(long user,String id) { return Document.of(doc(user,id)); }
  public IndexCheck checkIndex(long user,String id) {
    var d=doc(user,id);
    if(!"READY".equals(d.status)) throw new ApiException(409,"NO_INDEX","该资料没有已完成的向量索引");
    long stored=chunks.selectCount(Wrappers.<KnowledgeChunk>query().eq("user_id",user).eq("document_id",id).eq("index_version",d.indexVersion));
    long points=store.count(d);
    if(!doc(user,id).indexVersion.equals(d.indexVersion)) throw new ApiException(409,"JOB_CHANGED","索引已更新，请重新检查");
    return new IndexCheck(d.indexVersion,d.chunkCount,stored,points,stored>0 && d.chunkCount==stored && stored==points);
  }
  public List<Document> ocrRecords(long user,int page) {
    return docs.selectList(Wrappers.<KnowledgeDocument>query().eq("user_id",user).eq("source_type","OCR").eq("parsed",true)
        .orderByDesc("created_at","id").last(limit(page,10))).stream().map(Document::of).toList();
  }
  public AttachmentService.File download(long user,String id) { return files.download(user,doc(user,id).attachmentId); }
  public Page<Chunk> chunks(long user,String id,int page,int size) {
    var d=doc(user,id);
    var q=Wrappers.<KnowledgeChunk>query().eq("user_id",user).eq("document_id",id).eq("index_version",d.indexVersion);
    long total=chunks.selectCount(q);q.orderByAsc("chunk_index").last(limit(page,size));
    return new Page<>(chunks.selectList(q).stream().map(Chunk::of).toList(),total,page,size);
  }
  @Transactional public Document rename(long user,String id,Rename change) {
    var d=required(docs.lock(user,id));d.name=change.name().strip();d.updatedAt=Instant.now();docs.updateById(d);return Document.of(d);
  }
  @Transactional public void action(long user,String id,String action,String version) {
    var base=doc(user,id).knowledgeBaseId;var library=required(bases.lock(user,base));var d=required(docs.lock(user,id));
    if(version!=null && !d.indexVersion.equals(version)) throw new ApiException(409,"JOB_CHANGED","任务已更新，请刷新");
    switch(action) {
      case "delete" -> { retire(d);docs.deleteById(d.id); }
      case "cancel" -> {
        if(d.leaseUntil==null && !d.status.equals("QUEUED")) throw ApiException.invalid("任务已结束");
        d.batchId=null;reset(d,"CANCELLED");
      }
      case "scan","reindex","reparse","retry" -> {
        if(d.leaseUntil!=null || d.status.equals("QUEUED")) throw ApiException.invalid("已有任务正在处理");
        boolean scan=action.equals("scan");
        if(scan) {
          String vision=library.chatModelId.isBlank()?models.preferences(user).recognition():library.chatModelId;
          if(!d.fileType.equals("pdf") || vision==null || !models.available(user,vision).routing().vision())
            throw ApiException.invalid("请在知识库设置中选择视觉模型，再对 PDF 使用扫描件识别");
        }
        if(action.equals("reparse") && !d.mimeType.startsWith("audio/") && !d.sourceType.equals("OCR")) {
          docs.cache(user,id,d.indexVersion,null);d.reparse=true;
        }
        d.batchId=null;reset(d,"QUEUED",scan);
      }
      default -> throw ApiException.invalid("不支持该任务操作");
    }
    bases.touch(user,base);
  }
  // Defer retirement past the last possible in-flight Qdrant write (15 second deadline).
  private void retire(KnowledgeDocument d) {
    if(d.collectionName!=null) docs.retire(d,Instant.now().plusSeconds(d.leaseUntil==null?0:30));
  }
  private void reset(KnowledgeDocument d,String next) {
    reset(d,next,false);
  }
  private void reset(KnowledgeDocument d,String next,boolean scan) {
    d.scanPdf=scan;d.recoveryCount=0;
    retire(d);chunks.clear(d.userId,d.id);d.parsed=false;d.status=next;d.indexVersion=uuid();d.leaseUntil=null;
    d.dimension=null;d.collectionName=null;d.modelKey=null;d.errorMessage=null;d.progress=0;d.chunkCount=0;d.updatedAt=Instant.now();docs.updateById(d);
  }
}
