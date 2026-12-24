package com.studyflow;

import com.studyflow.tasks.TaskScheduleCalculator;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class TaskScheduleCalculatorTest {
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
