package com.studyflow.notification.vo;

import com.studyflow.notification.event.NoticeKind;
import java.time.*;
import java.util.*;

public final class NotificationViews {
  public record TaskOrigin(String executionId,String taskName,String triggerType,Instant scheduledAt,Instant startedAt,
      Instant finishedAt,String notificationResult,Instant emailSentAt,String qqState,Instant qqSentAt) {}
  public record Item(String id,String type,String level,String title,String content,String summary,
      boolean read,Instant createdAt,Instant readAt,String businessId,String businessType,String actionUrl,boolean unavailable,String emailState,TaskOrigin taskOrigin) {}
  public record Page(List<Item> items,long total) {}
  public record Summary(long totalCount,long unreadCount,long readCount) {}
  public record Channel(String id,String label,String status) {}
  public record Channels(List<Channel> accounts,List<Channel> bots,String verifiedEmail,boolean qqAvailable,String qqReason) {}
  public record Settings(boolean inApp,boolean browser,boolean sound,boolean email,boolean qqBot,String accountId,
      String recipient,String botId,boolean quiet,String start,String end,String timezone,Map<String,Boolean> events,
      Map<String,String> labels,String destinationVersion) {
    public boolean enabled(NoticeKind kind) { return kind.security() || events.getOrDefault(kind.preference,true); }
    public Instant deferUntil(Instant now) {
      if(!quiet) return now;
      var zone=ZoneId.of(timezone);var local=now.atZone(zone);var time=local.toLocalTime();
      var from=LocalTime.parse(start);var until=LocalTime.parse(end);
      boolean active=from.isBefore(until)?!time.isBefore(from)&&time.isBefore(until):!time.isBefore(from)||time.isBefore(until);
      if(!active) return now;
      var date=local.toLocalDate().plusDays(time.isBefore(until)?0:1);
      return date.atTime(until).atZone(zone).toInstant();
    }
  }
}
