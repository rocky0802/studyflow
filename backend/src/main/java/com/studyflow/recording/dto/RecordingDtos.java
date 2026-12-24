package com.studyflow.recording.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 录音接口的请求对象，只接收客户端输入，不暴露实体。 */
public final class RecordingDtos {
  private RecordingDtos() {}

  public record Bookmark(
      @Size(max = 64) String id,
      Long timestampMs,
      @Size(max = 120) String title,
      @Size(max = 40) String type,
      @Size(max = 300) String remark,
      @Size(max = 40) String createdAt) {}

  public record CreateRequest(
      @Pattern(regexp = "[A-Za-z0-9-]{8,40}") String id,
      @Size(max = 200) String title,
      @Size(max = 120) String course,
      @Size(max = 32) String scene,
      @Size(max = 32) String language,
      Long durationMs,
      Long sizeBytes,
      @Size(max = 80) String mimeType,
      List<Bookmark> bookmarks) {}

  public record UpdateRequest(
      @Size(max = 200) String title,
      @Size(max = 120) String course,
      @Size(max = 32) String scene,
      @Size(max = 32) String language,
      Long durationMs,
      List<Bookmark> bookmarks) {}

  public record TranscriptionRequest(@Size(max = 32) String language) {}

  public record SummaryRequest(@Size(max = 20) String type) {}

  public record ExportRequest(@Size(max = 20) String format) {}
}
