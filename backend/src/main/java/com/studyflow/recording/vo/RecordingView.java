package com.studyflow.recording.vo;

import com.studyflow.recording.dto.RecordingDtos.Bookmark;
import java.util.List;

/** 返回给前端的录音视图，字段与前端 RecordingRecord 契约保持一致。 */
public record RecordingView(
    String id,
    String title,
    String course,
    String scene,
    String language,
    long durationMs,
    long sizeBytes,
    String createdAt,
    String mimeType,
    String audioUrl,
    List<Bookmark> bookmarks,
    String transcriptionStatus,
    String summaryStatus,
    String transcriptText,
    String summaryText,
    String lastError) {

  public record Statistics(long total, long durationMs, long transcribed, long summarized) {}

  public record Capabilities(boolean asr, boolean summary, long maxFileSize) {}
}
