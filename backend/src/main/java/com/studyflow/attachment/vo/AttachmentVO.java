package com.studyflow.attachment.vo;

import com.studyflow.attachment.entity.Attachment;

public record AttachmentVO(String id,String name,String mime,long size,String status,String notice) {
  public static AttachmentVO of(Attachment a) {
    return new AttachmentVO(a.id,a.originalFilename,a.mimeType,a.fileSize,a.parseStatus,a.notice);
  }
}
