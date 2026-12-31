package com.studyflow.learning;

import com.studyflow.workspace.dto.WorkspaceRequests.Priority;
import com.studyflow.workspace.vo.WorkspaceViews.Todo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;

public final class PlanDtos {
  private PlanDtos() {}
  public enum Origin { MANUAL, AI, AUTO }
  public enum Kind { BASE, DOCUMENT, NOTE }
  public enum Sort { DATE, DEADLINE, PRIORITY, RECENT }
  public enum Frequency { OFF, DAILY, WEEKLY }
  public record Resource(@NotNull Kind kind,@NotBlank @Size(max=64) String id) {}
  public record ResourceOption(Kind kind,String id,String label,String baseId) {}
  public record TaskInput(@NotBlank @Size(max=200) String title,@Size(max=1000) String description,
      @Size(max=120) String courseName,@Size(max=1000) String objective,
      @NotNull LocalDate date,Instant deadline,@NotNull @Min(1) @Max(600) Integer estimatedMinutes,
      @NotNull Priority priority,@Size(max=15) List<@NotNull @Valid Resource> resources,Instant remindAt) {}
  public record Feedback(@NotNull @Min(1) @Max(5) Integer mastery,@NotNull @Min(1) @Max(5) Integer difficulty,
      @Min(0) @Max(1440) Integer actualMinutes,@Size(max=500) String gaps,@Size(max=1000) String notes) {}
  public record Task(Todo todo,String planId,Origin origin,String courseName,String objective,LocalDate date,
      int estimatedMinutes,long actualMinutes,Instant startedAt,boolean overdue,Instant remindAt,
      Feedback feedback,List<ResourceOption> resources) {}
  public record Statistics(LocalDate date,String timezone,long todayTotal,long todayCompleted,long todayPending,
      long todayInProgress,int todayCompletionRate,long totalCompleted,long todayStudyMinutes,int dailyTargetMinutes) {}
  public record Page<T>(List<T> items,long total) {}
  public record PlanInput(@NotBlank @Size(max=200) String title,@Size(max=1000) String description,
      @NotBlank @Size(max=1000) String objective,@NotNull LocalDate startDate,@NotNull LocalDate endDate,
      @NotNull @Min(5) @Max(600) Integer dailyMinutes) {}
  public record Plan(String id,PlanInput info,Origin origin,String status,String modelId,Instant createdAt) {}
  public record Draft(@NotNull @Valid PlanInput info,@NotEmpty @Size(max=42) List<@NotNull @Valid TaskInput> tasks) {}
  public record GenerationInput(@NotBlank @Size(max=2000) String goal,@Size(max=120) String direction,
      @Size(max=120) String level,@NotNull @Min(1) @Max(14) Integer days,@NotNull @Min(5) @Max(600) Integer dailyMinutes,
      LocalDate deadline,@Size(max=64) String modelId,@Size(max=15) List<@NotNull @Valid Resource> resources,
      boolean useHistory,boolean useProfile,@Size(max=36) String adjustPlanId) {}
  public record Confirm(@NotBlank @Size(max=36) String draftId,@NotNull @Valid Draft draft) {}
  public record Generation(String id,Origin origin,String status,String modelId,Instant createdAt,Draft draft) {}
  public record Routine(@NotNull Frequency frequency,@NotNull LocalTime time,boolean dailyDigest,
      @Valid GenerationInput input) {}
}
