package com.studyflow.workspace.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.time.Instant;

public final class WorkspaceRequests {
  private WorkspaceRequests() {}

  public enum Priority { LOW, NORMAL, HIGH }
  public enum Status { OPEN, IN_PROGRESS, COMPLETED, CANCELLED }
  public enum Source { NOTE, DOCUMENT, CHAT, SCHEDULED_TASK }

  public record Todo(@NotBlank @Size(max = 200) String title, @Size(max = 1000) String description,
      @NotNull Priority priority, Instant scheduledAt, Instant dueAt,
      Source sourceType, @Size(max = 64) String sourceId) {}
  public record TodoStatus(@NotNull Status status) {}
  public record SuggestionTodo(@NotNull Instant generatedAt, @NotNull @Min(0) @Max(2) Integer actionIndex) {}
  public record Heartbeat(@Positive long sequence, boolean active, @Size(max=36) String taskId) {
    public Heartbeat(long sequence,boolean active) { this(sequence,active,null); }
  }
}
