package com.studyflow.tasks;

import com.studyflow.common.ApiException;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.scheduling.support.CronExpression;

public final class TaskScheduleCalculator {
  private TaskScheduleCalculator() {}

  public static ZoneId zone(String value) {
    if(value==null)return com.studyflow.common.BusinessTime.ZONE;
    try { return ZoneId.of(value); }
    catch(DateTimeException invalid) { throw ApiException.invalid("执行时区无效"); }
  }

  public static Instant next(Map<String, Object> task, Instant after) {
    if (!Boolean.TRUE.equals(task.get("enabled"))) return null;
    ZoneId zone = zone((String) task.get("timezone"));
    int used=number(task.get("runCount"),0),limit=number(task.get("maxRuns"),Integer.MAX_VALUE);
    if(used>=limit) return null;
    LocalDate start=date(task.get("startAt")),end=date(task.get("endAt"));
    if(start!=null && end!=null && end.isBefore(start)) throw ApiException.invalid("结束日期不能早于开始日期");
    Instant floor=start==null?after:start.atStartOfDay(zone).toInstant().minusNanos(1);
    Instant cursor=after.isBefore(floor)?floor:after;
    Instant result=candidate(task,cursor,zone);
    return result!=null && end!=null && result.atZone(zone).toLocalDate().isAfter(end)?null:result;
  }

  static LocalDate date(Object value) {
    if(value==null || value.toString().isBlank()) return null;
    try {return LocalDate.parse(value.toString());}
    catch(DateTimeException ex){throw ApiException.invalid("日期格式应为 yyyy-MM-dd");}
  }

  private static Instant candidate(Map<String,Object> task,Instant after,ZoneId zone) {
    ZonedDateTime base=after.atZone(zone);
    String type = String.valueOf(task.get("schedule_type"));
    String runTime = String.valueOf(task.getOrDefault("run_time", "09:00"));
    int[] hm = time(Set.of("cron","interval").contains(type)?"00:00":runTime);
    if ("once".equals(type)) {
      Instant configured = timestamp(task.get("at"), zone, hm[0], hm[1]);
      return configured != null && configured.isAfter(after) ? configured : null;
    }
    if ("interval".equals(type)) {
      long seconds = Math.max(60, number(task.get("interval_seconds"), 3600));
      Instant anchor=task.get("anchor")==null?after.plusSeconds(seconds).truncatedTo(ChronoUnit.SECONDS):Instant.parse(task.get("anchor").toString());
      if(anchor.isAfter(after)) return anchor;
      return anchor.plusSeconds((Duration.between(anchor,after).getSeconds()/seconds+1)*seconds);
    }
    if ("daily".equals(type)) return atOrAfter(after.atZone(zone), hm[0], hm[1]).toInstant();
    if ("weekly".equals(type)) {
      Set<Integer> days = days(task.get("weekdays"));
      for (int i = 0; i < 8; i++) {
        ZonedDateTime candidate = base.toLocalDate().plusDays(i).atTime(hm[0],hm[1]).atZone(zone);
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
    int remaining=number(task.get("maxRuns"),Integer.MAX_VALUE)-number(task.get("runCount"),0);
    for (int i = 0; i < Math.min(count, remaining); i++) { Instant next = next(task, cursor); if (next == null) break; result.add(next); cursor = next; }
    return result;
  }

  public static void validateCron(String expression) {
    if (expression == null || expression.isBlank() || expression.trim().split("\\s+").length != 6) throw ApiException.invalid("Cron 必须使用六字段格式（秒 分 时 日 月 周）");
    try { CronExpression.parse(expression.trim()); }
    catch (IllegalArgumentException e) { throw ApiException.invalid("Cron 表达式格式无效"); }
  }

  private static ZonedDateTime atOrAfter(ZonedDateTime base, int hour, int minute) {
    var local=base.toLocalDate().atTime(hour,minute);
    var candidate=local.atZone(base.getZone());
    return candidate.isAfter(base)?candidate:local.plusDays(1).atZone(base.getZone());
  }
  private static int[] time(String value) {
    if(!value.matches("(?:[01]\\d|2[0-3]):[0-5]\\d")) throw ApiException.invalid("执行时间格式应为 HH:mm");
    var t=LocalTime.parse(value);return new int[]{t.getHour(),t.getMinute()};
  }
  static boolean allowedDay(Map<String,Object> task,Instant now) {
    return !"weekly".equals(task.get("scheduleType")) || days(task.get("weekdays"))
        .contains(now.atZone(zone((String)task.get("timezone"))).getDayOfWeek().getValue());
  }

  private static Set<Integer> days(Object value) {
    if(!(value instanceof Collection<?> c)||c.isEmpty()) throw ApiException.invalid("请选择执行星期");
    Set<Integer> out=new HashSet<>();
    for(Object v:c){int n=number(v,0);if(n<1||n>7)throw ApiException.invalid("执行星期无效");out.add(n);}
    return out;
  }
  private static int number(Object value,int fallback) { try { return Integer.parseInt(String.valueOf(value)); } catch(Exception e) { return fallback; } }
  private static Instant timestamp(Object value,ZoneId zone,int hour,int minute) { if(value==null) return null; String text=String.valueOf(value); try { return Instant.parse(text); } catch(Exception ignored) {} try { return LocalDateTime.parse(text).atZone(zone).toInstant(); } catch(Exception ignored) {} try { return LocalDate.parse(text).atTime(hour,minute).atZone(zone).toInstant(); } catch(Exception ignored) { return null; } }
  private static Instant cronNext(String expression, ZonedDateTime base, ZoneId zone) { validateCron(expression); ZonedDateTime next=CronExpression.parse(expression.trim()).next(base); return next==null?null:next.withZoneSameInstant(zone).toInstant(); }
}
