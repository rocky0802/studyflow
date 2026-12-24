package com.studyflow.tasks;

import com.studyflow.common.ApiException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.scheduling.support.CronExpression;

public final class TaskScheduleCalculator {
  private TaskScheduleCalculator() {}

  public static ZoneId zone(String value) {
    try { return ZoneId.of(value == null || value.isBlank() ? "Asia/Shanghai" : value); }
    catch (DateTimeException e) { throw ApiException.invalid("时区格式无效"); }
  }

  public static Instant next(Map<String, Object> task, Instant after) {
    if (!Boolean.TRUE.equals(task.get("enabled"))) return null;
    ZoneId zone = zone((String) task.get("timezone"));
    ZonedDateTime base = after.atZone(zone).plusSeconds(1).withNano(0);
    String type = String.valueOf(task.get("schedule_type"));
    String runTime = String.valueOf(task.getOrDefault("run_time", "09:00"));
    int[] hm = time(runTime);
    if ("once".equals(type)) {
      Instant configured = timestamp(task.get("at"), zone, hm[0], hm[1]);
      return configured != null && configured.isAfter(after) ? configured : null;
    }
    if ("interval".equals(type)) {
      long seconds = Math.max(60, number(task.get("interval_seconds"), 3600));
      Instant candidate = after.plusSeconds(seconds).truncatedTo(ChronoUnit.SECONDS);
      return candidate;
    }
    if ("daily".equals(type)) return atOrAfter(base, hm[0], hm[1]).toInstant();
    if ("weekly".equals(type)) {
      Set<Integer> days = days(task.get("weekdays"));
      for (int i = 0; i < 8; i++) {
        ZonedDateTime candidate = base.plusDays(i).withHour(hm[0]).withMinute(hm[1]).withSecond(0).withNano(0);
        if (days.contains(candidate.getDayOfWeek().getValue()) && candidate.isAfter(base)) return candidate.toInstant();
      }
      return null;
    }
    if ("monthly".equals(type)) {
      int day = Math.min(31, Math.max(1, number(task.get("day_of_month"), 1)));
      for (int i = 0; i < 14; i++) {
        YearMonth month = YearMonth.from(base.plusMonths(i));
        if (day > month.lengthOfMonth()) continue;
        ZonedDateTime candidate = month.atDay(day).atTime(hm[0], hm[1]).atZone(zone);
        if (candidate.isAfter(base)) return candidate.toInstant();
      }
      return null;
    }
    if ("cron".equals(type)) return cronNext(String.valueOf(task.get("cron_expression")), base, zone);
    throw ApiException.invalid("不支持的调度类型");
  }

  public static List<Instant> preview(Map<String, Object> task, Instant from, int count) {
    List<Instant> result = new ArrayList<>(); Instant cursor = from;
    for (int i = 0; i < Math.min(count, 20); i++) { Instant next = next(task, cursor); if (next == null) break; result.add(next); cursor = next; }
    return result;
  }

  public static void validateCron(String expression) {
    if (expression == null || expression.isBlank() || expression.trim().split("\\s+").length != 6) throw ApiException.invalid("Cron 必须使用六字段格式（秒 分 时 日 月 周）");
    try { CronExpression.parse(expression.trim()); }
    catch (IllegalArgumentException e) { throw ApiException.invalid("Cron 表达式格式无效"); }
  }

  private static ZonedDateTime atOrAfter(ZonedDateTime base, int hour, int minute) { ZonedDateTime candidate = base.withHour(hour).withMinute(minute).withSecond(0).withNano(0); return candidate.isAfter(base) ? candidate : candidate.plusDays(1); }
  private static int[] time(String value) { try { String[] parts = value.split(":"); int h=Integer.parseInt(parts[0]),m=Integer.parseInt(parts[1]); if(h>23||m>59) throw new Exception(); return new int[]{h,m}; } catch(Exception e) { throw ApiException.invalid("执行时间格式应为 HH:mm"); } }
  private static Set<Integer> days(Object value) { if (value instanceof Collection<?> c && !c.isEmpty()) { Set<Integer> out=new HashSet<>(); c.forEach(v -> { try { int n=Integer.parseInt(String.valueOf(v)); if(n>=1&&n<=7) out.add(n); } catch(Exception ignored) {} }); if(!out.isEmpty()) return out; } return Set.of(1); }
  private static int number(Object value,int fallback) { try { return Integer.parseInt(String.valueOf(value)); } catch(Exception e) { return fallback; } }
  private static Instant timestamp(Object value,ZoneId zone,int hour,int minute) { if(value==null) return null; String text=String.valueOf(value); try { return Instant.parse(text); } catch(Exception ignored) {} try { return LocalDateTime.parse(text).atZone(zone).toInstant(); } catch(Exception ignored) {} try { return LocalDate.parse(text).atTime(hour,minute).atZone(zone).toInstant(); } catch(Exception ignored) { return null; } }
  private static Instant cronNext(String expression, ZonedDateTime base, ZoneId zone) { validateCron(expression); ZonedDateTime next=CronExpression.parse(expression.trim()).next(base); return next==null?null:next.withZoneSameInstant(zone).toInstant(); }
}
