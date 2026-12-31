package com.studyflow.notification.listener;

import com.studyflow.notification.NotificationMapper;
import com.studyflow.bot.BotService;
import com.studyflow.common.ApiException;
import com.studyflow.notification.vo.NotificationViews.Settings;
import com.studyflow.logging.Events;
import com.studyflow.notification.entity.Message;
import com.studyflow.notification.event.*;
import com.studyflow.notification.mapper.DeliveryMapper;
import com.studyflow.notification.service.PreferenceService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.UUID;

@Component
public class NotificationListener {
  private final TransactionTemplate tx;
  private final PreferenceService prefs;
  private final NotificationMapper messages;
  private final DeliveryMapper deliveries;
  private final ApplicationEventPublisher publisher;
  private final BotService bots;
  public NotificationListener(PlatformTransactionManager manager,PreferenceService prefs,NotificationMapper messages,
                              DeliveryMapper deliveries,ApplicationEventPublisher publisher,BotService bots) {
    this.bots=bots;
    this.prefs=prefs;this.messages=messages;this.deliveries=deliveries;this.publisher=publisher;
    // Stage the inbox and durable delivery atomically. A savepoint isolates optional notification failures.
    tx=new TransactionTemplate(manager);tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
  }
  @EventListener public void receive(Notice event) {
    try { tx.executeWithoutResult(status->record(event)); }
    catch(RuntimeException e) {
      if(event.kind()==NoticeKind.EMAIL_TEST) throw e;
      Events.warn("notification","staging_failed",e,"kind",event.kind());
    }
  }
  public record Staging(String status, String messageId) {}

  public Staging stage(Notice event) {
    return tx.execute(status -> record(event, false));
  }

  // The inbox entry is the business result of a reminder, not an optional delivery.
  public Staging createReminder(Notice event) {
    return tx.execute(status -> record(event, true));
  }

  private void record(Notice e) { record(e, false); }

  private Staging record(Notice e, boolean required) {
    var p=prefs.get(e.userId());var kind=e.kind();
    if(!required&&!p.enabled(kind)) return new Staging("SKIPPED",null);
    boolean app=e.channels().contains("in_app");
    boolean visible=required||kind.security()||app&&p.inApp();
    boolean browser=p.enabled(kind)&&app&&p.browser();
    if(!visible&&!browser&&!email(e,p)&&!qq(e,p)) return new Staging("SKIPPED",null);
    var m=new Message();m.id=kind==NoticeKind.EMAIL_TEST?e.eventId():UUID.randomUUID().toString();
    m.userId=e.userId();m.relatedId=e.businessId();m.eventKey=kind.name()+":"+e.eventId();m.eventType=kind.name();
    m.notificationType=e.sourceModule();m.title=kind.title;m.content=e.content();m.createdAt=e.occurredAt();m.severity=kind.level;m.visible=visible;
    try {
      messages.insert(m);
    } catch(DuplicateKeyException conflict) {
      // A current read sees the winning transaction even if preferences established an older snapshot.
      String id=messages.eventIdForUpdate(m.userId,m.eventKey);
      if(id==null)throw conflict;
      Events.info("notification","duplicate_blocked","notificationId",id,"kind",kind);
      return new Staging("STAGED",id);
    }
    Events.info("notification","message_created","notificationId",m.id,"kind",e.kind());
    var due=p.deferUntil(e.occurredAt());
    boolean now=due.equals(e.occurredAt());
    if(visible||browser) publisher.publishEvent(new Notice.Change(m.userId,"created",m.id,now&&browser,now&&visible&&p.sound(),m.title,
        kind.module.equals("chat")&&m.relatedId!=null?m.relatedId:""));
    return required?new Staging("STAGED",m.id):enqueue(e,p,m.id);
  }

  private boolean email(Notice e,Settings p){return p.email()&&e.channels().contains("email")&&!e.kind().module.equals("mail");}
  private boolean qq(Notice e,Settings p){return p.qqBot()&&e.channels().contains("qqbot")&&!e.kind().module.equals("bot");}

  private Staging enqueue(Notice e,Settings p,String id){
    var due=p.deferUntil(e.occurredAt());
    boolean email=email(e,p);
    if(email) deliveries.enqueue(id,"EMAIL",due,p.destinationVersion());
    String state=email?"EMAIL_QUEUED":"STAGED";
    if(qq(e,p)) {
      try {
        deliveries.enqueue(id,"QQ",due,bots.boundVersion(e.userId(),p.botId()));
        state=email?"EMAIL_QQ_QUEUED":"QQ_QUEUED";
      } catch(ApiException ex) {
        Events.info("notification","qq_unavailable","notificationId",id,"code",ex.code());
        state=email?"EMAIL_QUEUED_QQ_SKIPPED":"QQ_SKIPPED";
      }
    }
    if(email||qq(e,p)) Events.info("notification","delivery_staged","notificationId",id,"kind",e.kind(),"status",state);
    return new Staging(state,id);
  }

  public Staging stageReminderChannels(Notice event,String messageId) {
    return tx.execute(status -> {
      var p=prefs.get(event.userId());
      return p.enabled(event.kind())?enqueue(event,p,messageId):new Staging("STAGED",messageId);
    });
  }
}
