package com.studyflow.notification.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("studyflow_notifications")
public class Message {
  @TableId(type=IdType.INPUT) public String id;
  public long userId;
  public String title,content,notificationType,relatedId,eventKey,eventType,severity;
  public boolean visible;
  public Instant createdAt,readAt,deletedAt;
}
