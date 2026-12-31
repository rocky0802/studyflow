package com.studyflow.attachment.service;

import com.studyflow.attachment.entity.Attachment;
import com.studyflow.attachment.storage.AttachmentStorage.Limits;
import com.studyflow.attachment.vo.AttachmentVO;
import com.studyflow.model.adapter.ImageAdapter.Upload;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

public interface AttachmentService {
  Limits limits();
  AttachmentVO upload(long user,String name,InputStream input);
  AttachmentVO get(long user,String id);
  Attachment lockForReference(long user,String id);
  List<AttachmentVO> recent(long user,int offset);
  record Recording(String id,String name,String status,java.time.Instant createdAt) {}
  List<Recording> recordings(long user,int page);
  String extracted(long user,String id);
  record File(Path path,AttachmentVO info) {}
  File download(long user,String id);
  byte[] page(long user,String id,int number);
  void remove(long user,String id);
  List<Attachment> ready(long user,List<String> ids);
  List<AttachmentVO> linked(long user,String message);
  void bind(long user,String message,List<Attachment> files);
  void registerOutputs(long user,String conversation,String task,List<Attachment> outputs);
  void releaseOutput(long user,String id);
  Upload image(Attachment file);
  String context(List<Attachment> files,String question,int bytes);
  void transcript(long user,String id,String text);
}
