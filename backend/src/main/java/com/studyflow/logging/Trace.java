package com.studyflow.logging;

import java.util.*;
import org.slf4j.MDC;

/** Scope restoration also supports nested callbacks and caller-runs executors. */
public final class Trace implements AutoCloseable {
  static final List<String> KEYS=List.of("traceId","requestId","userId","taskId","executionId","conversationId","documentId","botId");
  private final Map<String,String> previous=MDC.getCopyOfContextMap();
  private Trace(Map<String,String> context) { restore(context); }
  private static void restore(Map<String,String> context) {
    if(context==null) MDC.clear(); else MDC.setContextMap(context);
  }
  public static String id(){return UUID.randomUUID().toString();}
  public static Trace request(){return new Trace(Map.of("traceId",id(),"requestId",id()));}
  public static Trace background(){return new Trace(Map.of("traceId",id()));}
  public static Trace use(Map<String,String> context){return new Trace(context);}
  public static Map<String,String> capture(){
    var copy=new HashMap<String,String>();
    for(String key:KEYS)if(MDC.get(key)!=null)copy.put(key,MDC.get(key));
    copy.putIfAbsent("traceId",MDC.get("traceId")==null?id():MDC.get("traceId"));
    return Map.copyOf(copy);
  }
  public static void bind(String key,Object value){if(KEYS.contains(key)&&value!=null&&MDC.get("traceId")!=null)MDC.put(key,Events.safe(value));}
  public static Runnable wrap(Runnable job){return wrap(capture(),job);}
  public static Runnable independent(Runnable job){return ()->run(background(),job);}
  private static Runnable wrap(Map<String,String> context,Runnable job){
    return ()->run(use(context),job);
  }
  private static void run(Trace scope,Runnable job){
    try(scope){
      try {job.run();}catch(RuntimeException|Error e){Events.error("async","unhandled",e);throw e;}
    }
  }
  @Override public void close(){restore(previous);}
}
