package com.studyflow.notification.task;

import com.studyflow.mail.MailService;
import com.studyflow.bot.BotService;
import com.studyflow.common.ApiException;
import com.studyflow.common.BusinessTime;
import com.studyflow.logging.*;
import com.studyflow.notification.NotificationMapper;
import com.studyflow.notification.event.NoticeKind;
import com.studyflow.notification.mapper.DeliveryMapper;
import com.studyflow.notification.service.PreferenceService;
import com.studyflow.user.UserRepository;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class EmailWorker {
  private final DeliveryMapper jobs;
  private final NotificationMapper messages;
  private final PreferenceService preferences;
  private final UserRepository users;
  private final MailService mail;
  private final ExecutorService executor=Executors.newSingleThreadExecutor();
  private final AtomicBoolean active=new AtomicBoolean();
  private final BotService bots;
  public EmailWorker(DeliveryMapper jobs,NotificationMapper messages,PreferenceService preferences,UserRepository users,MailService mail,BotService bots) {
    this.bots=bots;
    this.jobs=jobs;this.messages=messages;this.preferences=preferences;this.users=users;this.mail=mail;
  }
  @PreDestroy public void stop() { executor.shutdownNow(); }
  @Scheduled(initialDelayString="${studyflow.notifications.start-delay:10000}",fixedDelay=5000) public void poll() {
    if(active.compareAndSet(false,true)) executor.execute(Trace.independent(()->{
      try { drain(); }
      catch(RuntimeException e) {
        Events.warn("worker","queue_unavailable",e);
      } finally { active.set(false); }
    }));
  }
  public void drain() {
    jobs.expire(Instant.now());
    var handled=new java.util.HashSet<String>();
    for(var job:jobs.due(Instant.now())) try(var scope=Trace.background()) {
      var now=Instant.now();String id=job.id();int n=job.attempts();
      String channel=job.channel();boolean qq="QQ".equals(channel);
      if(jobs.claim(id,channel,now,now.plusSeconds(180))!=1) continue;
      var m=messages.selectById(id);
      if(m==null) continue;
      Trace.bind("userId",m.userId);
      var p=preferences.get(m.userId);var kind=NoticeKind.valueOf(m.eventType);
      var owner=users.byId(m.userId).filter(u->u.active()&&(qq?p.qqBot():p.email()&&u.emailVerified()&&u.email().equalsIgnoreCase(p.recipient())&&job.version().equals(p.destinationVersion())));
      if(m.deletedAt!=null||owner.isEmpty()||!p.enabled(kind)) {
        jobs.finish(id,channel,"CANCELLED",n,"PREFERENCE_CHANGED",now,null);continue;
      }
      if(m.createdAt.plusSeconds(kind==NoticeKind.REMINDER?3600:43200).isBefore(now)) {
        jobs.finish(id,channel,"SKIPPED",n,"EXPIRED",now,null);continue;
      }
      var due=p.deferUntil(now);
      if(due.isAfter(now)||!handled.add(channel+":"+m.userId)) {
        jobs.finish(id,channel,"PENDING",n,null,due.isAfter(now)?due:now.plusSeconds(30),null);continue;
      }
      if(qq) {
        String state="SENT",reason=null;
        try {
          bots.sendBound(m.userId,p.botId(),job.version(),kind.title+"\n北京时间 "+BusinessTime.display(m.createdAt.atZone(BusinessTime.ZONE))+"\n请登录 StudyFlow 查看详情。");
        } catch(ApiException ex) {
          reason=ex.code();
          state=switch(reason){case "BOT_SEND_TIMEOUT","BOT_SEND_UNCONFIRMED"->"UNKNOWN";case "INVALID_REQUEST","NOT_FOUND"->"CANCELLED";default->"FAILED";};
        }
        jobs.finish(id,channel,state,n+1,reason,now,"SENT".equals(state)?Instant.now():null);
        Events.info("worker","qq_delivery","notificationId",job.id(),"status",state,"code",reason);
        continue;
      }
      var result=mail.submitNotification(m.userId,p.accountId(),p.recipient(),kind.title,
          kind.title+"\n北京时间 "+BusinessTime.display(m.createdAt.atZone(BusinessTime.ZONE))+"\n请登录 StudyFlow 查看详情。");
      String status=switch(result) {
        case ACCEPTED -> "SENT";
        case NOT_CONNECTED -> n<2?"RETRY_WAITING":"FAILED";
        case REJECTED -> "FAILED";
        case UNCERTAIN -> "UNKNOWN";
      };
      var level=switch(status){case "SENT" -> org.slf4j.event.Level.INFO;case "RETRY_WAITING" -> org.slf4j.event.Level.WARN;default -> org.slf4j.event.Level.ERROR;};
      Events.write(EmailWorker.class,level,"worker","email_delivery",null,"notificationId",job.id(),"status",status,"attempt",n+1,"result",result);
      jobs.finish(id,channel,status,n+1,status.equals("SENT")?null:result.name(),Instant.now().plusSeconds(n==0?60:300),status.equals("SENT")?Instant.now():null);
    } catch(RuntimeException e) {
      Events.error("worker","delivery_job_failed",e,"notificationId",job.id());throw e;
    }
  }
}
