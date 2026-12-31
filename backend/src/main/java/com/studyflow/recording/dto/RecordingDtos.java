package com.studyflow.recording.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.time.Instant;

public final class RecordingDtos {
  public record Bookmark(@NotBlank @Size(max=64) String id,@PositiveOrZero long timestampMs,
      @NotBlank @Size(max=160) String title,@Size(max=64) String type,@Size(max=1000) String remark,Instant createdAt) {}
  public record Create(String id,@NotBlank @Size(max=200) String title,@Size(max=120) String course,
      @Size(max=32) String scene,@Size(max=32) String language,@PositiveOrZero long durationMs,
      @Positive long sizeBytes,@NotBlank @Size(max=80) String mimeType,@Size(max=500) List<@NotNull @Valid Bookmark> bookmarks) {}
  public record Edit(@Size(max=200) String title,@Size(max=120) String course,@Size(max=32) String scene,
      @Size(max=32) String language,@Size(max=500) List<@NotNull @Valid Bookmark> bookmarks,
      @Size(max=900000) String transcriptText,@PositiveOrZero Long durationMs,
      @Size(max=900000) String summaryText,@Size(max=900000) String pointsText,@Size(max=900000) String outlineText) {}
  public record Task(String modelId,String language,String type,boolean autoSummary,String summaryModelId) {}
  public record Export(String format) {}
}
