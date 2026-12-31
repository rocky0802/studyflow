package com.studyflow;

import com.studyflow.tasks.TaskScheduleCalculator;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class TaskScheduleCalculatorTest {
  @Test void springGapDoesNotShiftTheFollowingDayAndAutumnOverlapDoesNotRepeat() {
    var task=Map.<String,Object>of("enabled",true,"schedule_type","daily","timezone","America/New_York","run_time","02:30");
    assertEquals(java.util.List.of(Instant.parse("2026-03-08T07:30:00Z"),Instant.parse("2026-03-09T06:30:00Z")),
        TaskScheduleCalculator.preview(task,Instant.parse("2026-03-08T05:00:00Z"),2));
    var fall=new java.util.HashMap<>(task);
    fall.put("run_time","01:30");
    assertEquals(Instant.parse("2026-11-02T06:30:00Z"),TaskScheduleCalculator.next(fall,Instant.parse("2026-11-01T06:00:00Z")));
  }
  @Test void onceUsesShanghaiMidnightAndNeverRollsForward(){
    var rule=Map.<String,Object>of("enabled",true,"schedule_type","once","at","2026-12-26","run_time","00:02");
    Instant time=Instant.parse("2026-12-25T16:02:00Z");
    assertEquals(java.util.List.of(time),TaskScheduleCalculator.preview(rule,time.minusSeconds(300),5));
    assertNull(TaskScheduleCalculator.next(rule,time));
  }
  @Test void monthlySkipsShortMonthsAndRespectsEndDateAndRemainingQuota(){
    var rule=new java.util.HashMap<String,Object>(Map.of("enabled",true,"schedule_type","monthly","day_of_month",31,"run_time","08:00","startAt","2027-02-01","endAt","2027-05-31","maxRuns",3,"runCount",1));
    var from=Instant.parse("2027-01-01T00:00:00Z");
    assertEquals(java.util.List.of(Instant.parse("2027-03-31T00:00:00Z"),Instant.parse("2027-05-31T00:00:00Z")),TaskScheduleCalculator.preview(rule,from,5));
    rule.put("runCount",2);assertEquals(1,TaskScheduleCalculator.preview(rule,from,5).size());
    rule.put("enabled",false);assertTrue(TaskScheduleCalculator.preview(rule,from,5).isEmpty());
  }
  @Test void cronDoesNotSkipNextSecond(){
    var rule=Map.<String,Object>of("enabled",true,"schedule_type","cron","cron_expression","0 0 8 * * ?");
    var time=Instant.parse("2026-12-25T00:00:00Z");assertEquals(time,TaskScheduleCalculator.next(rule,time.minusSeconds(1)));
  }
  @Test void dailyScheduleUsesTaskTimezoneAndRequestedTime() {
    Instant after = Instant.parse("2026-12-24T00:00:00Z");
    var task = Map.<String,Object>of("enabled",true,"schedule_type","daily","timezone","Asia/Shanghai","run_time","08:00");
    assertEquals(Instant.parse("2026-12-24T00:00:00Z"), TaskScheduleCalculator.next(task, after.minusSeconds(1)));
    assertEquals(Instant.parse("2026-12-25T00:00:00Z"), TaskScheduleCalculator.next(task, after));
  }

  @Test void weeklyScheduleFindsConfiguredWeekdays() {
    Instant after = Instant.parse("2026-12-24T00:00:00Z");
    var task = Map.<String,Object>of("enabled",true,"schedule_type","weekly","timezone","Asia/Shanghai","run_time","08:00","weekdays",java.util.List.of(1,3,5));
    assertEquals(Instant.parse("2026-12-25T00:00:00Z"), TaskScheduleCalculator.next(task, after));
  }

  @Test void cronRejectsMalformedExpressions() {
    assertThrows(RuntimeException.class, () -> TaskScheduleCalculator.validateCron("0 0 9 * *"));
    assertDoesNotThrow(() -> TaskScheduleCalculator.validateCron("0 0 9 * * ?"));
  }
}
