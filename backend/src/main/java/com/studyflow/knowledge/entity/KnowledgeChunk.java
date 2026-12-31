package com.studyflow.knowledge.entity;

import com.baomidou.mybatisplus.annotation.*;

@TableName("knowledge_chunk")
public class KnowledgeChunk {
  @TableId(type=IdType.INPUT) public String id;
  public String documentId,knowledgeBaseId,indexVersion,section,content;
  public long userId;
  public int chunkIndex,tokenEstimate;
  public Integer pageNumber;
  public Integer tokenCount;
  public String contentHash;
}
