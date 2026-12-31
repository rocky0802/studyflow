package com.studyflow.knowledge.service;

import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.vo.KnowledgeViews.*;
import java.util.List;

public interface RetrievalService {
  Result retrieve(long user,List<String> ids,Query query);
  record Context(Selection selection,String system,String reference,Result result) {}
  Context prepare(long user,Selection selection,String question,int budget);
  void save(long user,String message,Context context);
  Selection selection(long user,String message);
  List<Citation> sources(long user,String message);
}
