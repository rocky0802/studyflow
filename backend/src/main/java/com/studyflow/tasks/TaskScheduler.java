package com.studyflow.tasks;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component("scheduledTaskPoller")
public class TaskScheduler {
  private final ScheduledTaskService service;
  public TaskScheduler(ScheduledTaskService service){this.service=service;}
  @Scheduled(fixedDelayString="${studyflow.tasks.poll-ms:15000}")
  public void poll(){service.dispatchDue();}
}
