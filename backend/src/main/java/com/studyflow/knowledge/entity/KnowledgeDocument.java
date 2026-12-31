package com.studyflow.knowledge.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("knowledge_document")
public class KnowledgeDocument {
  @TableId(type=IdType.INPUT) public String id;
  public String knowledgeBaseId,attachmentId,name,sourceType,sourceId,fileType,mimeType,contentHash,status,indexVersion;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String batchId;
  public long userId,fileSize;
  public boolean parsed,reparse,scanPdf;
  public int progress,chunkCount,recoveryCount;
  @TableField(select=false,updateStrategy=FieldStrategy.NEVER) public String extractedText;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String collectionName;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String modelKey;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public Integer dimension;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String errorMessage;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public String notice;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public Instant leaseUntil;
  public Instant createdAt,updatedAt;
  public String getId() { return id; }
  public long getUserId() { return userId; }
  public String getKnowledgeBaseId() { return knowledgeBaseId; }
  public String getStatus() { return status; }
  public String getIndexVersion() { return indexVersion; }
}
