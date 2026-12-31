package com.studyflow.tasks;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.junit.jupiter.api.Assertions.*;

class ScheduledTaskClockTest {
  @Test void sessionOffsetDoesNotBlockDispatchButRealClockDriftDoes() {
    try(var source=new SingleConnectionDataSource("jdbc:h2:mem:taskClock;MODE=MySQL",true)) {
      var db=new JdbcTemplate(source);
      for(String zone:new String[]{"+08:00","+00:00","-07:00"}) {
        db.execute("SET TIME ZONE '"+zone+"'");
        assertTrue(ScheduledTaskService.databaseClockAligned(db,Instant.now()),zone);
      }
      assertFalse(ScheduledTaskService.databaseClockAligned(db,Instant.now().minusSeconds(60)));
      assertFalse(ScheduledTaskService.databaseClockAligned(db,Instant.now().plusSeconds(60)));
    }
  }
}
