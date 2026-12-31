package com.studyflow.logging;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.context.event.*;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.boot.web.server.PortInUseException;
import org.springframework.context.ApplicationListener;

/** Registered before context refresh so initialization failures are visible too. */
public final class StartupLogging implements ApplicationListener<SpringApplicationEvent> {
  private static final Logger SUMMARY=LoggerFactory.getLogger("startup.summary");
  private final long pid=ProcessHandle.current().pid();
  private long start;
  private boolean loggingReady;

  @Override public void onApplicationEvent(SpringApplicationEvent event) {
    if(event instanceof ApplicationStartingEvent){
      start=System.nanoTime();
      loggingReady=false;
    }else if(event instanceof ApplicationEnvironmentPreparedEvent){
      // Boot has now installed logback-spring.xml. Never log arguments or environment values.
      loggingReady=true;
      Events.info("startup","application_starting","pid",pid,"javaVersion",Runtime.version().toString(),
          "springBootVersion",SpringBootVersion.getVersion());
      SUMMARY.info("StudyFlow 正在启动 (PID {})",pid);
    }else if(loggingReady && event instanceof ApplicationReadyEvent ready){
      long ms=ready.getTimeTaken()!=null?ready.getTimeTaken().toMillis():Events.ms(start);
      Integer port=ready.getApplicationContext() instanceof WebServerApplicationContext web && web.getWebServer()!=null
          ?web.getWebServer().getPort():null;
      Events.info("startup","application_ready","pid",pid,"port",port,"ms",ms,"result","success");
      SUMMARY.info("StudyFlow 启动成功，耗时 {} ms{}",ms,port==null?"":"，端口 "+port);
    }else if(loggingReady && event instanceof ApplicationFailedEvent failed){
      long ms=Events.ms(start);
      Integer port=occupiedPort(failed.getException());
      Events.error("startup","application_failed",failed.getException(),"pid",pid,"ms",ms,"result","failed","port",port);
      SUMMARY.error("StudyFlow 启动失败，耗时 {} ms{}",ms,port==null?"":"：端口 "+port+" 已被占用");
    }
  }

  private static Integer occupiedPort(Throwable failure){
    Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
    for(Throwable cause=failure;cause!=null&&seen.add(cause);cause=cause.getCause()){
      if(cause instanceof PortInUseException inUse)return inUse.getPort();
    }
    return null;
  }
}
