package com.studyflow.attachment.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.Instant;

@TableName("studyflow_attachments")
public class Attachment {
  @TableId(type=IdType.INPUT) public String id;
  public long userId,fileSize;
  public boolean generatedImage;
  public String originalFilename,storageKey,mimeType,fileExtension,sha256,uploadStatus,parseStatus,notice;
  public Instant createdAt,updatedAt;
  public boolean image() { return mimeType.startsWith("image/"); }
  public boolean audio() { return mimeType.startsWith("audio/"); }
}
