package com.studyflow.model.client;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CallControl {
  private final AtomicBoolean cancelled = new AtomicBoolean();
  private Runnable abort = () -> {};
  private volatile Integer httpStatus;
  private volatile String retryAfter;
  ModelAttempt attempt;
  private String model,effort;
  private volatile long streamDeadlineNanos;
  private volatile boolean streamFirstChunk;
  private volatile int streamIdleTimeoutMs=120000;
  private volatile String streamTimeoutMessage;
  private volatile boolean expired;
  public synchronized void expire(){expired=true;abort.run();}
  public CallControl metadata(String model,String effort){this.model=model;this.effort=effort;return this;}
  ModelAttempt begin(com.studyflow.model.entity.AiProvider provider,String resource,Object body){
    httpStatus=null;retryAfter=null;attempt=new ModelAttempt(provider,resource,body,model,effort);
    streamFirstChunk=false;
    streamTimeoutMessage=null;
    streamIdleTimeoutMs=provider.requestSettings().streamIdleTimeoutMs();
    streamDeadlineNanos=body instanceof java.util.Map<?,?> map && Boolean.TRUE.equals(map.get("stream"))
        ? System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(
            effort==null?provider.requestSettings().textFirstTokenTimeoutMs():provider.requestSettings().reasoningFirstTokenTimeoutMs()) : 0;
    model=null;effort=null;return attempt;
  }
  public void usage(com.fasterxml.jackson.databind.JsonNode root){if(attempt!=null)attempt.usage(root);}
  public void streamProgress(){
    if(streamDeadlineNanos==0)return;
    streamFirstChunk=true;
    streamDeadlineNanos=System.nanoTime()+java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(streamIdleTimeoutMs);
  }
  public void endStream(){streamDeadlineNanos=0;}
  public void emit(java.util.function.Consumer<AiModelClient.Chunk> sink,AiModelClient.Chunk chunk){
    if(streamDeadlineNanos!=0 && chunk!=null &&
        ((chunk.content()!=null&&!chunk.content().isEmpty())||(chunk.reasoning()!=null&&!chunk.reasoning().isEmpty()))) {
      streamProgress();
    }
    if(attempt!=null){attempt.observe(chunk.content(),chunk.reasoning(),chunk.usage());attempt.phase="consumer";}
    sink.accept(chunk);
    if(attempt!=null)attempt.phase="response";
  }
  public void recordStatus(int status) { httpStatus=status; }
  public Integer httpStatus() { return httpStatus; }
  public void recordRetryAfter(String value) { retryAfter=value; }
  public String retryAfter() { return retryAfter; }
  public synchronized void bind(Runnable action) { abort = action; if (cancelled.get()||expired) action.run(); }
  public synchronized void cancel() { cancelled.set(true); abort.run(); }
  public boolean cancelled() { return cancelled.get(); }
  public void check() {
    if(expired)throw new UpstreamException(null,"TIMEOUT","智能体已达到总执行时限");
    if(streamTimeoutMessage!=null) throw new UpstreamException(null,"TIMEOUT",streamTimeoutMessage);
    if(streamDeadlineNanos!=0 && System.nanoTime()>streamDeadlineNanos) {
      streamTimeoutMessage=streamFirstChunk?"模型流式响应空闲超时":"模型首个响应超时";
      synchronized(this) { abort.run(); }
      throw new UpstreamException(null,"TIMEOUT",streamTimeoutMessage);
    }
    if (cancelled()) throw new CancellationException();
  }
}
