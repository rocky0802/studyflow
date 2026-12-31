package com.studyflow.notification.service;

import com.studyflow.auth.SessionService;
import com.studyflow.logging.*;
import com.studyflow.common.ApiException;
import com.studyflow.notification.event.Notice.Change;
import jakarta.annotation.PreDestroy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.util.*;
import java.util.concurrent.*;

@Service
public class NotificationStream {
  private final SessionService sessions;
  private final Map<SseEmitter,SessionService.SessionIdentity> clients=new ConcurrentHashMap<>();
  private final ThreadPoolExecutor writes=new ThreadPoolExecutor(2,4,30,TimeUnit.SECONDS,
      new ArrayBlockingQueue<>(512),new ThreadPoolExecutor.AbortPolicy());
  public NotificationStream(SessionService sessions) { this.sessions=sessions; }
  public synchronized SseEmitter connect(SessionService.SessionIdentity owner) {
    if(clients.values().stream().filter(c->c.userId()==owner.userId()).count()>=8)
      throw new ApiException(429,"STREAM_LIMIT","通知连接过多，请关闭其他页面");
    var emitter=new SseEmitter(900000L);
    emitter.onCompletion(()->clients.remove(emitter));emitter.onTimeout(()->close(emitter));emitter.onError(e->clients.remove(emitter));
    clients.put(emitter,owner);send(emitter,owner,"ready",Map.of());return emitter;
  }
  @TransactionalEventListener public void changed(Change change) {
    clients.forEach((client,owner)->{
      if(owner.userId()==change.userId()) send(client,owner,"notification."+change.action(),
          Map.of("id",change.id(),"sound",change.sound(),"browser",change.browser(),"title",change.title(),"conversation",change.conversation()));
    });
  }
  @Scheduled(fixedDelay=20000) public void heartbeat() {
    clients.forEach((client,owner)->send(client,owner,"heartbeat",Map.of()));
  }
  private void send(SseEmitter client,SessionService.SessionIdentity owner,String name,Object data) {
    try {
      writes.execute(Trace.wrap(()->{
        Trace.bind("userId",owner.userId());
        try {
          if(!clients.containsKey(client)) return;
          String id=owner.sessionId();
          boolean active=id.startsWith("legacy:")?sessions.resolve(id.substring(7)).equals(owner):sessions.active(owner);
          if(!active) { close(client);return; }
          try {
            client.send(SseEmitter.event().name(name).data(data));
          } catch(java.io.IOException disconnected) {
            // The servlet container dispatches write errors and completes the async request.
            clients.remove(client);
          }
        } catch(Exception e) { Events.warn("notification","delivery_interrupted",e,"kind",name);close(client); }
      }));
    } catch(RejectedExecutionException busy) { Events.warn("worker","notification_queue_full",busy);close(client); }
  }
  private void close(SseEmitter client) {
    if(clients.remove(client)==null)return;
    try { client.complete(); } catch(IllegalStateException disconnected) { /* Container already closed the response. */ }
  }
  @PreDestroy public void shutdown() { clients.keySet().forEach(this::close);writes.shutdownNow(); }
}
