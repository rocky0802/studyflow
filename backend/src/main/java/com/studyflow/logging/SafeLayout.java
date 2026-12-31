package com.studyflow.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.LayoutBase;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;

public final class SafeLayout extends LayoutBase<ILoggingEvent> {
  private static final Pattern CONTROLS=Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");
  private static final Pattern MIGRATION=Pattern.compile("(Detected applied migration not resolved locally: |Detected failed migration to version |Migration checksum mismatch for migration version )(\\d{1,10})(?=[.\\s]|$)");
  private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS").withZone(com.studyflow.common.BusinessTime.ZONE);
  @Override public String doLayout(ILoggingEvent e) {
    var m=e.getMDCPropertyMap();String name=e.getLoggerName();
    boolean trusted=name.startsWith("runtime.") && name.indexOf('.',8)>0 && e.getMarkerList()!=null && e.getMarkerList().contains(Events.SAFE);
    String source=trusted?name.substring(name.indexOf('.',8)+1):name;
    var line=new StringBuilder(TIME.format(Instant.ofEpochMilli(e.getTimeStamp()))).append(" level=").append(e.getLevel())
        .append(" app=").append(Events.safe(context.getProperty("app"))).append(" thread=").append(Events.safe(e.getThreadName()));
    for(String key:Trace.KEYS)if(m.containsKey(key)||key.equals("traceId")||key.equals("requestId"))
      line.append(' ').append(key).append('=').append(Events.safe(m.get(key)));
    line.append(" class=").append(Events.safe(source));
    // Third-party SQL/HTTP messages and throwable messages can contain arbitrary private data.
    if(trusted)line.append(' ').append(CONTROLS.matcher(e.getMessage()).replaceAll("_"));
    else {
      line.append(" module=framework event=diagnostic");
      for(var t=e.getThrowableProxy();t!=null;t=t.getCause()) {
        line.append(" cause=").append(Events.safe(t.getClassName()));
        if("org.flywaydb.core.api.exception.FlywayValidateException".equals(t.getClassName()) && t.getMessage()!=null){
          var match=MIGRATION.matcher(t.getMessage());
          if(match.find()){
            String issue=switch(match.group(1)){
              case "Detected applied migration not resolved locally: " -> "missing";
              case "Detected failed migration to version " -> "failed";
              default -> "checksum";
            };
            line.append(" migrationIssue=").append(issue).append(" migrationVersion=").append(match.group(2));
          }
        }
        var frames=t.getStackTraceElementProxyArray();
        if(frames!=null && frames.length>0) {
          var f=frames[0].getStackTraceElement();
          line.append(" at=").append(Events.safe(f.getClassName())).append('.').append(Events.safe(f.getMethodName())).append(':').append(f.getLineNumber());
        }
      }
    }
    return line.append('\n').toString();
  }
}
