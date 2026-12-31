package com.studyflow.recording.vo;

import com.studyflow.recording.dto.RecordingDtos.Bookmark;
import java.time.Instant;
import java.util.List;

public record RecordingView(String id,String title,String course,String scene,String language,long durationMs,
    long sizeBytes,String mimeType,String audioUrl,List<Bookmark> bookmarks,String transcriptionStatus,
    String transcriptText,String transcriptLanguage,String summaryStatus,String summaryText,String pointsText,
    String noteId,String taskType,String lastError,String asrModel,String textModel,Long elapsedMs,Instant createdAt,Instant updatedAt,
    String outlineText,boolean hasAiResults,boolean hasTranscript) {
  public record Statistics(long total,long durationMs,long transcribed,long summarized) {}
  public record Capabilities(boolean asr,boolean summary,long maxFileSize) {}
}
