package com.studyflow.knowledge.service;

import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.attachment.vo.AttachmentVO;
import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.vo.KnowledgeViews.*;
import java.util.List;

public interface KnowledgeService {
  Page<Base> list(long user,String keyword,String category,String sort,int page,int size);
  Stats stats(long user);
  Base get(long user,String id);
  Base save(long user,String id,Settings changes);
  void remove(long user,String id);
  void rebuild(long user,String id);
  List<AttachmentVO> attachments(long user,int offset);
  Document attach(long user,String base,Import request);
  Document importNote(long user,String base,String id);
  Document importOcr(long user,String base,String id);
  List<Document> batch(long user,String base,Batch request);
  Document document(long user,String id);
  IndexCheck checkIndex(long user,String id);
  List<Document> ocrRecords(long user,int page);
  Page<Document> documents(long user,String base,String keyword,String type,String status,int page,int size);
  Page<Chunk> chunks(long user,String id,int page,int size);
  Document rename(long user,String id,Rename change);
  void action(long user,String id,String action,String version);
  AttachmentService.File download(long user,String id);
}
