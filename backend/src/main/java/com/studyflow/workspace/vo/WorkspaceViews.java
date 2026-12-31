package com.studyflow.workspace.vo;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class WorkspaceViews {
  private WorkspaceViews() {}

  public record Welcome(String nickname, String avatarUrl, LocalDate date, String weekday,
      String timezone, String greeting) {}
  public record Todo(String id, String title, String description, String priority, String status,
      Instant scheduledAt, Instant dueAt, Instant completedAt, String sourceType, String sourceId) {}
  public record Progress(long planned, long completed, long pending, Integer percent, Integer targetMinutes,
      long studySeconds) {}
  public record Documents(long total, long parsed, long indexed, long pending, long failed) {}
  public record Statistics(long weekSeconds, long previousWeekSeconds, Double changePercent,
      long todaySeconds, long monthSeconds, long totalSeconds, long totalCompleted,
      Documents documents, long weekCompleted, long weekPlanned, long weekScheduledCompleted,
      Integer weekCompletionPercent, int streak, int longestStreak, LocalDate lastLearningDate,
      boolean studiedToday) {}
  public record Day(LocalDate date, long studySeconds, long completedTasks, long activities) {}
  public record Trend(List<Day> days, long totalSeconds) {}
  public record Activity(String type, String title, String summary, Instant occurredAt,
      String sourceId, String path) {}
  public record Overview(Welcome welcome, Progress progress, Statistics statistics, List<Todo> todos,
      Trend trend, List<Activity> activities) {}
  public record Session(String id, Instant startedAt, Instant endedAt, long sequence) {}
  public record Suggestion(String title, String content, String recommendedContent,
      int recommendedMinutes, List<String> recommendedActions, List<String> sources,
      String modelId, String status, Instant generatedAt) {}
}
