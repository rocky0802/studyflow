package com.studyflow.tasks;

import com.studyflow.learning.StudyRoutines;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component("scheduledTaskPoller")
public class TaskScheduler {
  private final ScheduledTaskService service;
  private final StudyRoutines learning;
  public TaskScheduler(ScheduledTaskService service,StudyRoutines learning){this.service=service;this.learning=learning;}
  @Scheduled(fixedDelayString="${studyflow.tasks.poll-ms:15000}")
  public void poll(){
    com.studyflow.logging.Trace.independent(service::dispatchDue).run();
    com.studyflow.logging.Trace.independent(learning::dispatchDue).run();
  }
}
