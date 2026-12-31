package com.studyflow.ocr;

import static com.studyflow.ocr.OcrRepository.ts;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

import com.studyflow.common.ApiException;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.client.UpstreamException;
import jakarta.annotation.PreDestroy;
import java.net.ConnectException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class OcrWorker {
  private static final Logger log=LoggerFactory.getLogger(OcrWorker.class);
  private final OcrRepository repo;
  private final OcrService service;
  private final OcrRecognition recognition;
  private final TransactionTemplate tx;
  private final ConcurrentMap<String,CallControl> running=new ConcurrentHashMap<>();
  private final Semaphore slots=new Semaphore(OcrService.WORKERS);
  private final ExecutorService workers=Executors.newFixedThreadPool(OcrService.WORKERS,r->thread(r,"ocr-worker"));
  private final ScheduledExecutorService queue=Executors.newSingleThreadScheduledExecutor(r->thread(r,"ocr-queue"));
  private final ScheduledThreadPoolExecutor deadlines=new ScheduledThreadPoolExecutor(1,r->thread(r,"ocr-deadline"));
  private Instant cleanAfter=Instant.EPOCH;

  OcrWorker(OcrRepository repo,OcrService service,OcrRecognition recognition,TransactionTemplate tx) {
    this.repo=repo;this.service=service;this.recognition=recognition;this.tx=tx;
    deadlines.setRemoveOnCancelPolicy(true);
  }

  private static Thread thread(Runnable work,String name) {
    var t=new Thread(work,name);t.setDaemon(true);return t;
  }

  @EventListener(ApplicationReadyEvent.class)
  void start() { queue.scheduleWithFixedDelay(this::tick,0,350,MILLISECONDS); }

  private void tick() {
    try {
      Instant now=Instant.now();
      repo.expire(now);
      var snapshot=Map.copyOf(running);
      if(!snapshot.isEmpty()) {
        var active=Set.copyOf(repo.processingIds(snapshot.keySet()));
        snapshot.forEach((id,call)->{ if(!active.contains(id))call.cancel(); });
      }
      int capacity=slots.availablePermits();
      if(capacity>0)for(var task:repo.tasks("""
          WHERE t.task_status IN ('PENDING','RETRYING') AND t.due_at<=? AND t.deadline_at>?
          ORDER BY t.due_at,t.created_at,t.id LIMIT ?
          """,ts(now),ts(now),capacity)) {
        if(!slots.tryAcquire())break;
        try {
          if(!repo.claim(task,Instant.now())) { slots.release();continue; }
          workers.execute(()->{try { execute(task); } finally { slots.release(); }});
        } catch(RuntimeException e) { slots.release();throw e; }
      }
      if(cleanAfter.isBefore(now)) { cleanAfter=now.plusSeconds(600);cleanUploads(now.minusSeconds(86400)); }
    } catch(RuntimeException e) { log.warn("OCR queue heartbeat failed ({})",e.getClass().getSimpleName()); }
  }

  private void cleanUploads(Instant before) {
    for(var file:repo.staleFiles(before))tx.executeWithoutResult(status->{
      if(repo.lockExistingUser(file.user()))repo.cleanUpload(file,before);
    });
  }

  private void execute(OcrRepository.Task task) {
    var control=new CallControl();
    running.put(task.id(),control);
    ScheduledFuture<?> deadline=null;
    int retries=service.maxRetries;
    try {
      var current=repo.task(task.userId(),task.id());
      if(!"PROCESSING".equals(current.status()))return;
      boolean local=LocalOcrClient.PROFILE.equals(task.profile());
      var route=local?null:service.route(task.userId(),task.engineId());
      if(!local&&!task.revision().equals(route.revision()))
        throw new ApiException(409,"OCR_ROUTE_CHANGED","模型或供应商配置已变更，请刷新并重新确认后提交新任务");
      boolean testing=task.fileId()==null;
      var probe=testing?recognition.probe(task):null;
      var image=testing?probe.image():repo.image(task.userId(),task.fileId());
      var provider=local?null:route.provider();
      if(testing&&!local)retries=Math.min(retries,provider.requestSettings().testMaxRetries());
      long remaining=Duration.between(Instant.now(),task.deadlineAt()).toMillis();
      if(remaining<=0)return;
      int timeout=(int)Math.min(remaining,service.attemptMs);
      if(!local)timeout=Math.min(timeout,testing?provider.requestSettings().testTimeoutMs():provider.timeoutMs());
      deadline=deadlines.schedule(control::expire,timeout,MILLISECONDS);
      control.check();
      var out=local?service.local.read(task,image,timeout,control)
          :recognition.read(provider.route(provider.endpointType(),timeout,provider.endpointOverride()),task,image,control);
      if(testing)recognition.verify(OcrRecognition.Mode.valueOf(task.mode()),probe,out);
      control.check();
      tx.executeWithoutResult(status->{
        if(repo.finish(task,"COMPLETED",null,null,out.usage().isEmpty()?null:out.usage().toString(),Instant.now())&&!testing)
          repo.insertResult(task.id(),out.raw(),out.result().toString());
      });
    } catch(CancellationException ignored) {
      // The persisted cancellation or expiry takes precedence over any upstream response.
    } catch(ApiException failure) {
      fail(task,control,failure,retries);
    } catch(RuntimeException failure) {
      log.warn("OCR execution failed ({})",failure.getClass().getSimpleName());
      fail(task,control,new ApiException(500,"OCR_EXECUTION_FAILED","识别任务未能完成，未自动重发"),retries);
    } finally {
      if(deadline!=null)deadline.cancel(false);
      running.remove(task.id(),control);
    }
  }

  private void fail(OcrRepository.Task task,CallControl control,ApiException failure,int retries) {
    if(control.cancelled())return;
    Instant now=Instant.now();
    String message="TIMEOUT".equals(failure.code())?"识别请求超时，供应商可能已处理，未自动重发":failure.getMessage();
    if(task.attempts()<retries&&retryable(failure)) {
      var due=now.plusMillis(Math.max(2000L<<task.attempts(),retryAfterMs(control.retryAfter(),now)));
      if(due.isBefore(task.deadlineAt())) {
        repo.scheduleRetry(task.id(),failure.code(),message,due,now);
        return;
      }
    }
    log.warn("OCR task {} failed: profile={}, code={}",task.id(),task.profile(),failure.code());
    repo.finish(task,"FAILED",failure.code(),message,null,now);
  }

  static boolean retryable(ApiException failure) {
    if("OCR_BUSY".equals(failure.code()))return true;
    if(!(failure instanceof UpstreamException upstream))return false;
    if("UPSTREAM_HTTP_429".equals(upstream.code())||"UPSTREAM_HTTP_503".equals(upstream.code()))return true;
    if(!"NETWORK_ERROR".equals(upstream.code()))return false;
    for(Throwable cause=upstream.getCause();cause!=null;cause=cause.getCause())if(cause instanceof ConnectException)return true;
    return false;
  }

  static long retryAfterMs(String value,Instant now) {
    if(value==null)return 0;
    String input=value.strip();
    if(input.matches("[0-9]+")) {
      try { return Math.min(601,Long.parseLong(input))*1000; }
      catch(NumberFormatException e) { return 601_000; }
    }
    try { return Math.max(0,Math.min(601_000,Duration.between(now,ZonedDateTime.parse(input,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis())); }
    catch(DateTimeParseException | ArithmeticException e) { return 0; }
  }

  @PreDestroy void close() {
    queue.shutdownNow();running.values().forEach(CallControl::cancel);workers.shutdownNow();deadlines.shutdownNow();
  }
}
