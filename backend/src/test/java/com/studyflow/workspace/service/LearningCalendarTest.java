package com.studyflow.workspace.service;

import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class LearningCalendarTest {
  @Test void shanghaiNewYearKeepsEachSecondOnItsOwnDate() {
    var now=ZonedDateTime.parse("2027-01-01T00:00:07+08:00[Asia/Shanghai]");
    var calendar=new WorkspaceService.LearningCalendar(now);
    long end=now.toInstant().toEpochMilli();
    calendar.interval(end-18000,end);
    assertEquals(11,calendar.seconds(now.toLocalDate().minusDays(1)));
    assertEquals(7,calendar.seconds(now.toLocalDate()));
    assertEquals(18000,calendar.weekMs);
  }

  @Test void shanghaiMondaySplitsMidnightAndComparesSameTimeLastWeek() {
    var now=ZonedDateTime.parse("2026-12-21T00:00:20+08:00[Asia/Shanghai]");
    var calendar=new WorkspaceService.LearningCalendar(now);
    long end=now.toInstant().toEpochMilli();
    long previous=now.minusWeeks(1).toInstant().toEpochMilli();
    calendar.interval(end-30000,end);
    calendar.interval(previous-12000,previous+8000);
    assertEquals(20000,calendar.weekMs);
    assertEquals(12000,calendar.previousMs);
    assertEquals(10,calendar.seconds(now.toLocalDate().minusDays(1)));
    assertEquals(20,calendar.seconds(now.toLocalDate()));
  }
}
