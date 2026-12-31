package com.studyflow.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.*;
import ch.qos.logback.core.encoder.LayoutWrappingEncoder;
import ch.qos.logback.core.rolling.*;
import ch.qos.logback.core.status.ErrorStatus;
import ch.qos.logback.core.util.FileSize;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** One async consumer routes each event once, with a deliberate second copy for errors. */
public final class RuntimeFiles extends UnsynchronizedAppenderBase<ILoggingEvent> {
  static final List<String> CHANNELS=List.of("app","access","ai","task","security","error");
  private final Map<String,RollingFileAppender<ILoggingEvent>> files=new HashMap<>();
  // Isolate disk errors from Spring Boot's fatal Logback configuration status checks.
  private final ContextBase disk=new ContextBase();
  private static final Pattern ARCHIVE=Pattern.compile("studyflow-("+String.join("|",CHANNELS)+")\\.(\\d{4}-\\d{2}-\\d{2})\\.\\d+\\.log\\.gz");
  private String directory;
  private int history;
  private FileSize size,cap;
  public void setDirectory(String value){directory=value;}
  public void setHistory(int value){history=Math.min(5,value);}
  public void setMaxFileSize(String value){size=FileSize.valueOf(value);}
  public void setTotalSizeCap(String value){cap=FileSize.valueOf(value);}
  private LayoutWrappingEncoder<ILoggingEvent> encoder(){
    var layout=new SafeLayout();layout.setContext(disk);layout.start();
    var encoder=new LayoutWrappingEncoder<ILoggingEvent>();encoder.setContext(disk);encoder.setCharset(StandardCharsets.UTF_8);
    encoder.setLayout(layout);encoder.start();return encoder;
  }
  private void diskError(Exception cause){
    disk.getStatusManager().add(new ErrorStatus("Log file maintenance failed",this,cause));
  }
  private LocalDate oldestDay(){return LocalDate.now(com.studyflow.common.BusinessTime.ZONE).minusDays(history-1L);}
  @Override public void start(){
    if(history<1||size.getSize()<1||cap.getSize()/CHANNELS.size()<size.getSize()) {
      addError("Require history >= 1 and total archive cap >= 6 * max file size");return;
    }
    disk.putProperty("app",context.getProperty("app"));disk.start();
    expire();
    for(String channel:CHANNELS) {
      var file=new RollingFileAppender<ILoggingEvent>();file.setContext(disk);file.setName(channel);
      var active=Path.of(directory,"studyflow-"+channel+".log");
      // After long downtime, don't asynchronously compress an already expired file.
      try{
        if(Files.isRegularFile(active,LinkOption.NOFOLLOW_LINKS) && Files.getLastModifiedTime(active,LinkOption.NOFOLLOW_LINKS)
            .toInstant().isBefore(oldestDay().atStartOfDay(com.studyflow.common.BusinessTime.ZONE).toInstant()))Files.deleteIfExists(active);
      }catch(IOException|SecurityException e){diskError(e);}
      file.setFile(active.toString());
      file.setEncoder(encoder());
      var policy=new SizeAndTimeBasedRollingPolicy<ILoggingEvent>();policy.setContext(disk);policy.setParent(file);
      policy.setFileNamePattern(directory+"/archive/studyflow-"+channel+".%d{yyyy-MM-dd}.%i.log.gz");
      // The size scan starts at today. expire() separately enforces the inclusive date cutoff.
      policy.setMaxHistory(history);policy.setCleanHistoryOnStart(true);policy.setMaxFileSize(size);
      policy.setTotalSizeCap(new FileSize(cap.getSize()/CHANNELS.size()));
      policy.start();file.setRollingPolicy(policy);file.start();files.put(channel,file);
    }
    super.start();
    maintain();
    disk.getScheduledExecutorService().scheduleWithFixedDelay(this::maintain,1,1,TimeUnit.HOURS);
  }
  // Logback's normal rollover needs a write. Check idle channels too, without synthetic events.
  private synchronized void maintain(){
    if(!isStarted())return;
    for(var file:files.values())try{
      var active=new java.io.File(file.getFile());
      if(file.isStarted()&&active.length()>0&&file.getTriggeringPolicy().isTriggeringEvent(active,null))file.rollover();
    }catch(RuntimeException e){diskError(e);}
    expire();
  }
  // Also cover archives older than Logback's bounded startup lookback after long downtime.
  private void expire(){
    var oldest=oldestDay();
    try{
      var archive=Path.of(directory,"archive");
      if(!Files.isDirectory(archive,LinkOption.NOFOLLOW_LINKS))return;
      try(var paths=Files.newDirectoryStream(archive,"studyflow-*.log.gz")){
        for(Path path:paths){
          var match=ARCHIVE.matcher(path.getFileName().toString());
          if(!match.matches()||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))continue;
          try{if(LocalDate.parse(match.group(2)).isBefore(oldest))Files.deleteIfExists(path);}
          catch(DateTimeException ignored){ /* Not a valid archive date. */ }
          catch(IOException|SecurityException e){diskError(e);}
        }
      }
    }catch(IOException|RuntimeException e){diskError(e);}
  }
  @Override protected synchronized void append(ILoggingEvent event){
    String name=event.getLoggerName();int end=name.indexOf('.',8);
    String channel=name.startsWith("runtime.")&&end>0?name.substring(8,end):"app";
    files.getOrDefault(channel,files.get("app")).doAppend(event);
    if(event.getLevel()==Level.ERROR&&!channel.equals("error"))files.get("error").doAppend(event);
  }
  @Override public synchronized void stop(){super.stop();files.values().forEach(RollingFileAppender::stop);disk.stop();}
}
