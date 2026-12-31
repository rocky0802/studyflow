package com.studyflow.logging;

import com.studyflow.common.ApiException;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

/** Only identifiers, counters and controlled state names are accepted. Never pass payloads. */
public final class Events {
  private Events() {}
  private static final StackWalker CALLER=StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
  private static final Set<String> FIELDS=Set.of("method","route","startedAt","status","ms","result","exception","slow","sse",
      "pid","port","javaVersion","springBootVersion","tool","step","authorized","approved","retries","userId",
      "deviceKnown","reused","nextRunAt","notificationId","logicalId","channel","retryPlanned",
      "phase","taskId","conversationId","executionId","trigger","scheduledAt","retry","provider","providerId","model","protocol",
      "effort","sentEffort","upstreamId","firstMs","inputTokens","outputTokens","totalTokens","reasoningTokens","callId","attempt",
      "count","fileId","messageId","documentId","botId","kind","code","detached","continuing","fallback","stream","operation","action","saved","imap","smtp");
  private static final Pattern IDENTIFIER=Pattern.compile("[a-zA-Z0-9_.$/:{}*+@-]{1,200}");
  static final org.slf4j.Marker SAFE=org.slf4j.MarkerFactory.getMarker("STUDYFLOW_SAFE");
  private static final Pattern SECRET=Pattern.compile("(?i)((?:^|[^a-z0-9])(?:sk-|tvly-|ghp_)|bearer|password|apikey|api_key|authorization|cookie|eyJ[\\w-]+\\.|://|@)");
  static String safe(Object value) {
    if(value==null)return "UNKNOWN";
    if(!(value instanceof String || value instanceof Number || value instanceof Boolean || value instanceof Enum<?> || value instanceof java.time.Instant))return "REDACTED";
    String s=value.toString();
    return IDENTIFIER.matcher(s).matches()&&!SECRET.matcher(s).find()?s:"REDACTED";
  }
  public static long ms(long start) { return (System.nanoTime()-start)/1_000_000; }
  public static void info(String module,String event,Object... fields){ write(CALLER.getCallerClass(),Level.INFO,module,event,null,fields); }
  public static void warn(String module,String event,Throwable ex,Object... fields){ write(CALLER.getCallerClass(),Level.WARN,module,event,ex,fields); }
  public static void error(String module,String event,Throwable ex,Object... fields){ write(CALLER.getCallerClass(),Level.ERROR,module,event,ex,fields); }
  public static void write(Class<?> source,Level level,String module,String event,Throwable ex,Object... fields) {
    String channel=switch(module){
      case "security","auth" -> "security";
      case "access" -> "access";
      case "ai","model","chat","image","search","prompt","transcription","ocr","rag","agent" -> "ai";
      case "task","tasks","async","worker","scheduler" -> "task";
      default -> "app";
    };
    var logger=LoggerFactory.getLogger("runtime."+channel+"."+source.getName());
    if(!logger.isEnabledForLevel(level))return;
    var line=new StringBuilder("module=").append(safe(module)).append(" event=").append(safe(event));
    for(int i=0;i+1<fields.length;i+=2)if(fields[i] instanceof String key && FIELDS.contains(key))
      line.append(' ').append(key).append('=').append(safe(fields[i+1]));
    Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
    for(Throwable t=ex;t!=null && seen.add(t);t=t.getCause()) {
      line.append(t==ex?" exception=":" cause=").append(safe(t.getClass().getName()));
      if(t instanceof ApiException api)line.append(" code=").append(safe(api.code()));
      if(t instanceof SQLException sql)line.append(" sqlState=").append(safe(sql.getSQLState())).append(" vendorCode=").append(sql.getErrorCode());
      int n=0;
      for(var frame:t.getStackTrace()) {
        if(n>0&&!frame.getClassName().startsWith("com.studyflow."))continue;
        line.append(" at=").append(safe(frame.getClassName())).append('.').append(safe(frame.getMethodName())).append(':').append(frame.getLineNumber());
        if(++n==4)break;
      }
    }
    logger.atLevel(level).addMarker(SAFE).log(line.toString());
  }
}
