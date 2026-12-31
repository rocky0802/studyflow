package com.studyflow.attachment.storage;

import com.studyflow.attachment.entity.Attachment;
import com.studyflow.common.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@Component
public class AttachmentStorage {
  public record Limits(long image,long document,long audio,int count,Set<String> extensions) {}
  private static final Map<String,String> TYPES=new HashMap<>();
  private static final Map<String,String> DOWNLOAD_ONLY=Map.of("zip","application/zip","rar","application/vnd.rar",
      "7z","application/x-7z-compressed","mp4","video/mp4","mov","video/quicktime");
  public static boolean downloadableOnly(Attachment a) {
    return "UNSUPPORTED".equals(a.parseStatus) && DOWNLOAD_ONLY.containsKey(a.fileExtension);
  }
  static {
    TYPES.putAll(DOWNLOAD_ONLY);
    for(String ext:"png jpeg webp gif".split(" ")) TYPES.put(ext,"image/"+ext);
    TYPES.put("jpg","image/jpeg");TYPES.put("mp3","audio/mpeg");TYPES.put("m4a","audio/mp4");
    TYPES.put("wav","audio/wav");TYPES.put("webm","audio/webm");TYPES.put("pdf","application/pdf");
    TYPES.put("doc","application/msword");TYPES.put("xls","application/vnd.ms-excel");TYPES.put("ppt","application/vnd.ms-powerpoint");
    String office="application/vnd.openxmlformats-officedocument.";
    TYPES.put("docx",office+"wordprocessingml.document");TYPES.put("xlsx",office+"spreadsheetml.sheet");TYPES.put("pptx",office+"presentationml.presentation");
    for(String ext:"txt md csv tsv json xml java py js ts html css sql cpp c go yaml yml".split(" ")) TYPES.put(ext,"text/plain");
  }
  private final Path root;
  private final Path generatedRoot;
  public final Limits limits;
  public AttachmentStorage(@Value("${studyflow.ai.image-directory}") String generatedDir,@Value("${studyflow.attachments.directory}") String dir,@Value("${studyflow.attachments.image}") DataSize image,
      @Value("${studyflow.attachments.document}") DataSize doc,@Value("${studyflow.attachments.audio}") DataSize audio,
      @Value("${studyflow.attachments.count}") int count) {
    root=Path.of(dir).toAbsolutePath().normalize();
    generatedRoot=Path.of(generatedDir).toAbsolutePath().normalize();
    limits=new Limits(image.toBytes(),doc.toBytes(),audio.toBytes(),Math.max(1,Math.min(count,20)),Set.copyOf(TYPES.keySet()));
  }
  public Path path(Attachment a) { return (a.generatedImage?generatedRoot:root).resolve(Long.toString(a.userId)).resolve(UUID.fromString(a.storageKey).toString()); }
  public Attachment generated(long user,String id,String mime,byte[] data) {
    var a=new Attachment();a.generatedImage=true;a.userId=user;a.id=id;a.storageKey=id;
    a.mimeType=mime;a.fileExtension=mime.substring(6);a.originalFilename="生成图片-"+id+"."+a.fileExtension;
    a.fileSize=data.length;a.createdAt=a.updatedAt=Instant.now();a.uploadStatus="UPLOADED";a.parseStatus="READY";
    try { a.sha256=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data)); }
    catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    return a;
  }
  public Attachment save(long user,String filename,InputStream input) {
    if(filename==null || filename.length()>240 || filename.matches("(?s).*[\\p{Cntrl}\\p{Cf}/\\\\:].*") || filename.lastIndexOf('.')<1)
      throw ApiException.invalid("文件名无效");
    var a=new Attachment();a.userId=user;a.originalFilename=filename;
    a.fileExtension=filename.substring(filename.lastIndexOf('.')+1).toLowerCase(Locale.ROOT);
    a.mimeType=TYPES.get(a.fileExtension);
    if(a.mimeType==null) throw ApiException.invalid("不支持该附件类型");
    long limit=a.image()?limits.image():a.audio()?limits.audio():limits.document();
    a.id=UUID.randomUUID().toString();a.storageKey=UUID.randomUUID().toString();
    var file=path(a);boolean created=false;
    try {
      Files.createDirectories(file.getParent());
      var hash=MessageDigest.getInstance("SHA-256");
      try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
        created=true;
        byte[] buf=new byte[65536];int n;
        while((n=input.read(buf))!=-1) {
          if((a.fileSize+=n)>limit) throw new ApiException(413,"ATTACHMENT_LIMIT","文件超过该类型大小限制");
          hash.update(buf,0,n);out.write(buf,0,n);
        }
      }
      if(a.fileSize==0) throw ApiException.invalid("不能上传空文件");
      validate(a,file);
      a.sha256=HexFormat.of().formatHex(hash.digest());a.createdAt=a.updatedAt=Instant.now();
      a.uploadStatus="UPLOADED";a.parseStatus=a.audio()?"AUDIO_PENDING":a.image()?"READY":"UPLOADED";
      if(DOWNLOAD_ONLY.containsKey(a.fileExtension)) {
        a.parseStatus="UNSUPPORTED";a.notice="仅供下载，不会解析或将文件内容发给模型";
      }
      if(a.fileExtension.equals("gif")) a.notice="模型仅使用 GIF 首帧";
      return a;
    } catch(Exception e) {
      if(created) remove(a);
      if(e instanceof ApiException api) throw api;
      throw new ApiException(503,"UPLOAD_FAILED","无法读取或保存附件",e);
    }
  }
  private void validate(Attachment a,Path file) throws IOException {
    if(a.image()) {
      try(var in=Files.newInputStream(file)) {
        if(!ImageDecoder.readChat(in).mime().equals(a.mimeType)) throw ApiException.invalid("图片格式与后缀不一致");
      }
      return;
    }
    byte[] bytes;
    try(var in=Files.newInputStream(file)) { bytes=in.readNBytes(4096); }
    String h=new String(bytes,StandardCharsets.ISO_8859_1);
    boolean ok=switch(a.fileExtension) {
      case "mp3" -> h.startsWith("ID3") && h.length()>10 || bytes.length>3 && bytes[0]==-1 && (bytes[1]&0xe0)==0xe0;
      case "wav" -> h.startsWith("RIFF") && h.startsWith("WAVE",8) && h.contains("fmt ");
      case "m4a" -> h.startsWith("ftyp",4) && (h.startsWith("M4A ",8) || h.contains("isom") || h.contains("mp42"));
      case "webm" -> h.startsWith("\u001aE\u00df\u00a3") && h.contains("webm") && !h.contains("V_VP");
      case "pdf" -> h.startsWith("%PDF-");
      case "zip" -> a.fileSize>=22 && (h.startsWith("PK\003\004") || h.startsWith("PK\005\006"));
      case "rar" -> h.startsWith("Rar!\032\007\000") || h.startsWith("Rar!\032\007\001\000");
      case "7z" -> a.fileSize>=32 && h.startsWith("7z\u00bc\u00af\047\034");
      case "mp4" -> h.startsWith("ftyp",4) && h.length()>=16 && h.substring(8,12).matches("isom|iso[2-9]|mp4[12]|avc1|M4V |dash");
      case "mov" -> h.startsWith("ftypqt  ",4) && h.length()>=16;
      case "doc","xls","ppt" -> h.startsWith("\u00d0\u00cf\u0011\u00e0\u00a1\u00b1\u001a\u00e1");
      case "docx","xlsx","pptx" -> h.startsWith("PK\003\004");
      default -> !h.contains("\0") && !h.startsWith("%PDF-") && !h.startsWith("PK\003\004");
    };
    if(!ok) throw ApiException.invalid("附件内容与文件格式不符");
  }
  public void remove(Attachment a) {
    try { Files.deleteIfExists(path(a)); }
    catch(IOException ex) { com.studyflow.logging.Events.warn("attachment","cleanup_failed",ex); }
  }
}
