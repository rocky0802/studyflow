package com.studyflow.knowledge.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("knowledge_base")
public class KnowledgeBase {
  @TableId(type=IdType.INPUT) public String id;
  public long userId;
  public String name,description,category,icon,tags,embeddingModelId,rerankModelId,chatModelId,splitStrategy,strategy;
  public boolean pinned;
  public int chunkSize,chunkOverlap,topK;
  @TableField(updateStrategy=FieldStrategy.ALWAYS) public Double similarityThreshold;
  public Instant createdAt,updatedAt;
  public long getUserId() { return userId; }
  public String getId() { return id; }
}
