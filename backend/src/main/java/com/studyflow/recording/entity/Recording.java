package com.studyflow.recording.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;

/** 录音主表实体。转写与摘要状态取值为 unavailable / waiting / processing / completed / failed。 */
@TableName("studyflow_recordings")
public class Recording {

  @TableId(type = IdType.INPUT)
  private String id;
  private Long userId;
  private String title;
  private String course;
  private String scene;
  private String language;
  private Long durationMs;
  private Long sizeBytes;
  private String mimeType;
  private String audioKey;
  private String bookmarksJson;
  private String transcriptionStatus;
  private String transcriptText;
  private String transcriptLanguage;
  private String summaryStatus;
  private String summaryText;
  private String lastError;
  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;

  public String getId() { return id; }
  public void setId(String value) { this.id = value; }
  public Long getUserId() { return userId; }
  public void setUserId(Long value) { this.userId = value; }
  public String getTitle() { return title; }
  public void setTitle(String value) { this.title = value; }
  public String getCourse() { return course; }
  public void setCourse(String value) { this.course = value; }
  public String getScene() { return scene; }
  public void setScene(String value) { this.scene = value; }
  public String getLanguage() { return language; }
  public void setLanguage(String value) { this.language = value; }
  public Long getDurationMs() { return durationMs; }
  public void setDurationMs(Long value) { this.durationMs = value; }
  public Long getSizeBytes() { return sizeBytes; }
  public void setSizeBytes(Long value) { this.sizeBytes = value; }
  public String getMimeType() { return mimeType; }
  public void setMimeType(String value) { this.mimeType = value; }
  public String getAudioKey() { return audioKey; }
  public void setAudioKey(String value) { this.audioKey = value; }
  public String getBookmarksJson() { return bookmarksJson; }
  public void setBookmarksJson(String value) { this.bookmarksJson = value; }
  public String getTranscriptionStatus() { return transcriptionStatus; }
  public void setTranscriptionStatus(String value) { this.transcriptionStatus = value; }
  public String getTranscriptText() { return transcriptText; }
  public void setTranscriptText(String value) { this.transcriptText = value; }
  public String getTranscriptLanguage() { return transcriptLanguage; }
  public void setTranscriptLanguage(String value) { this.transcriptLanguage = value; }
  public String getSummaryStatus() { return summaryStatus; }
  public void setSummaryStatus(String value) { this.summaryStatus = value; }
  public String getSummaryText() { return summaryText; }
  public void setSummaryText(String value) { this.summaryText = value; }
  public String getLastError() { return lastError; }
  public void setLastError(String value) { this.lastError = value; }
  public LocalDateTime getCreatedAt() { return createdAt; }
  public void setCreatedAt(LocalDateTime value) { this.createdAt = value; }
  public LocalDateTime getUpdatedAt() { return updatedAt; }
  public void setUpdatedAt(LocalDateTime value) { this.updatedAt = value; }
}
