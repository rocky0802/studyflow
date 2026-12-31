package com.studyflow.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("ai_image_tasks")
public class ImageTask {
  @TableId(type=IdType.INPUT) public String id;
  public long userId;
  public String conversationId,modelConfigId,modelName,protocol,endpoint,prompt,parametersJson;
  public String status,errorCode,errorMessage,resultJson;
  public Long latencyMs;
  public boolean testRequest;
  public Instant createdAt,expiresAt;
}
