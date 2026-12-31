package com.studyflow.logging;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

@Component @Order(Ordered.HIGHEST_PRECEDENCE)
public class AccessFilter extends OncePerRequestFilter {
  private static final String STATE=AccessFilter.class.getName();
  private final long slowMs;
  public AccessFilter(@Value("${studyflow.logging.slow-ms:2000}") long slowMs){this.slowMs=slowMs;}
  @Override protected boolean shouldNotFilterAsyncDispatch(){return false;}
  @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws IOException,ServletException {
    if(req.getAttribute(STATE) instanceof Access pending){
      try(var scope=Trace.use(pending.context)){chain.doFilter(req,res);}return;
    }
    try(var scope=Trace.request()){
      res.setHeader("X-Trace-ID",MDC.get("traceId"));res.setHeader("X-Request-ID",MDC.get("requestId"));
      Access access=new Access(req,res);req.setAttribute(STATE,access);
      try {chain.doFilter(req,res);}
      catch(IOException|ServletException|RuntimeException|Error e){
        access.escaped=true;failure(req,500,e);throw e;
      } finally {
        access.context=Trace.capture();
        if(req.isAsyncStarted()){
          try {req.getAsyncContext().addListener(access);}catch(IllegalStateException completed){access.finish();}
        }else access.finish();
      }
    }
  }
  public static boolean notificationStreamInterrupted(HttpServletRequest req,Throwable ex){
    if(!(ex instanceof IOException) || !(req.getAttribute(STATE) instanceof Access a)
        || !a.res.isCommitted() || !a.isSse() || !"/api/notifications/stream".equals(route(req)))return false;
    a.exception=ex.getClass().getSimpleName();
    a.disconnected=true;
    return true;
  }
  public static void failure(HttpServletRequest req,int status,Throwable ex){
    if(req.getAttribute(STATE) instanceof Access a)a.exception=ex.getClass().getSimpleName();
    boolean security=status==401||status==403;
    Events.write(handler(req),status>=500&&status!=504?Level.ERROR:Level.WARN,security?"security":module(req),
        security?"access_denied":"request_failed",ex,"status",status,"operation",operation(req),"route",route(req));
  }
  private static Class<?> handler(HttpServletRequest r){
    return r.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE) instanceof HandlerMethod h?h.getBeanType():AccessFilter.class;
  }
  private static String operation(HttpServletRequest r){
    return r.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE) instanceof HandlerMethod h?h.getMethod().getName():"filter";
  }
  private static String module(HttpServletRequest r){
    String[] path=handler(r).getPackageName().split("\\.");
    return path.length>=3 && handler(r)!=AccessFilter.class?path[2]:"http";
  }
  private static String route(HttpServletRequest r){
    Object pattern=r.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
    if(pattern!=null)return pattern.toString();
    String path=r.getRequestURI().substring(r.getContextPath().length());
    for(String prefix:new String[]{"/api/workspace/","/api/ai/","/api/chat/","/api/knowledge-","/api/location/","/api/notification","/api/"})
      if(path.startsWith(prefix))return prefix+"**";
    return "unmapped";
  }
  private final class Access implements AsyncListener {
    final HttpServletRequest req;final HttpServletResponse res;
    final long start=System.nanoTime();final Instant started=Instant.now();final AtomicBoolean logged=new AtomicBoolean();
    volatile Map<String,String> context=Trace.capture();volatile String exception="none";boolean escaped;
    volatile boolean disconnected;
    Access(HttpServletRequest req,HttpServletResponse res){this.req=req;this.res=res;}
    boolean isSse(){return res.getContentType()!=null&&res.getContentType().startsWith("text/event-stream");}
    void finish(){
      if(!logged.compareAndSet(false,true))return;
      int status=escaped&&res.getStatus()<400?500:res.getStatus();
      String path=req.getRequestURI().substring(req.getContextPath().length());
      if(status<400&&(path.startsWith("/assets/")||path.equals("/favicon.ico")||path.equals("/actuator/health")||path.equals("/api/health")))return;
      boolean sse=isSse();
      long ms=Events.ms(start);boolean slow=!sse&&ms>=slowMs;
      if((status==401||status==403)&&exception.equals("none"))Events.warn("security","access_denied",null,"status",status,"route",route(req));
      if(status<400&&!req.getMethod().equals("GET")&&handler(req)!=AccessFilter.class)
        Events.write(handler(req),Level.INFO,module(req),"request_completed",null,"operation",operation(req),"status",status);
      Events.write(AccessFilter.class,status>=400||slow||(!disconnected&&!exception.equals("none"))?Level.WARN:Level.INFO,"access","http",null,
          "method",req.getMethod(),"route",route(req),"operation",operation(req),"startedAt",started,"status",status,"ms",ms,
          "result",status>=400?"failed":exception.equals("none")?"success":"interrupted","exception",exception,"slow",slow,"sse",sse);
    }
    public void onComplete(AsyncEvent e){try(var scope=Trace.use(context)){finish();}}
    public void onTimeout(AsyncEvent e){exception="timeout";}
    public void onError(AsyncEvent e){try(var scope=Trace.use(context)){
      if(notificationStreamInterrupted(req,e.getThrowable()))return;
      exception=e.getThrowable()==null?"async_error":e.getThrowable().getClass().getSimpleName();
      Events.warn("async","response_interrupted",e.getThrowable(),"route",route(req));
    }}
    public void onStartAsync(AsyncEvent e){e.getAsyncContext().addListener(this);}
  }
}
