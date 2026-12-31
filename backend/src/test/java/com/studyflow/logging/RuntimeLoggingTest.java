package com.studyflow.logging;

import ch.qos.logback.classic.*;
import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiExceptionHandler;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.flywaydb.core.api.ErrorCode;
import org.flywaydb.core.api.ErrorDetails;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.*;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

class RuntimeLoggingTest {
  @TempDir Path dir;
  final LoggerContext context=(LoggerContext)LoggerFactory.getILoggerFactory();
  final Logger logger=context.getLogger("runtime");
  final Level level=logger.getLevel();
  final boolean additive=logger.isAdditive();
  final RuntimeFiles files=new RuntimeFiles();
  void start(Path path,String size,String cap){
    files.setContext(context);files.setDirectory(path.toString());files.setHistory(5);
    files.setMaxFileSize(size);files.setTotalSizeCap(cap);files.start();
    logger.setLevel(Level.INFO);logger.setAdditive(false);logger.addAppender(files);
  }
  void start(){start(dir,"50MB","1GB");}
  @AfterEach void close(){
    logger.detachAppender(files);logger.setLevel(level);logger.setAdditive(additive);files.stop();
  }
  Path path(String channel){return dir.resolve("studyflow-"+channel+".log");}
  String read(String channel)throws IOException{return Files.readString(path(channel));}

  @Test void routesOnceAndFiltersUntrustedFieldsAndFrameworkMessages()throws Exception{
    start();
    for(var channel:RuntimeFiles.CHANNELS)assertThat(path(channel)).isRegularFile();
    Events.info("worker","run","password","privateValue");
    Events.warn("security","access_denied",new RuntimeException("privateValue"));
    Events.error("chat","generation_failed",new IOException("privateValue"),"model","sk-privateValue","upstreamId","x\nprivateValue");
    var foreign=context.getLogger("runtime.external.client");
    foreign.warn("Authorization: Bearer privateValue",new IllegalStateException("Cookie: privateValue"));
    assertThat(read("app")).contains("module=framework event=diagnostic","IllegalStateException");
    assertThat(read("security")).contains("access_denied");assertThat(read("task")).contains("event=run");
    assertThat(read("ai")).contains("model=REDACTED","upstreamId=REDACTED").isEqualTo(read("error"));
    assertThat(read("error").lines()).hasSize(1);
    for(var channel:RuntimeFiles.CHANNELS)assertThat(read(channel)).doesNotContain("privateValue");
  }

  @Test void flywayDiagnosticsExposeOnlyIssueAndVersion()throws Exception{
    start();
    var failure=new FlywayValidateException(new ErrorDetails(ErrorCode.VALIDATE_ERROR,"privateValue"),
        "Detected applied migration not resolved locally: 26.\nprivateValue");
    context.getLogger("runtime.external.client").error("privateValue",new IllegalStateException("privateValue",failure));
    assertThat(read("error")).contains("migrationIssue=missing migrationVersion=26").doesNotContain("privateValue","Detected applied");
  }

  @Test void correlatesHttpFailuresWithoutPayloads()throws Exception{
    start();var filter=new AccessFilter(0);var handler=new ApiExceptionHandler();
    for(int status:new int[]{500,409}){
      var req=new MockHttpServletRequest("POST","/api/test/privateValue");var res=new MockHttpServletResponse();
      req.addHeader("X-Trace-ID","privateValue");req.addHeader("Authorization","privateValue");req.setQueryString("key=privateValue");
      req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/api/test/{id}");
      filter.doFilter(req,res,(r,s)->{
        Trace.bind("userId",37);
        var response=status==500?handler.unexpected(new IllegalStateException("privateValue",new NullPointerException("privateValue")),req)
            :handler.conflict(new DataIntegrityViolationException("privateValue",new SQLException("privateValue","23000",1062)),req);
        res.setStatus(response.getStatusCode().value());
        assertThat(response.getBody().toString()).contains(res.getHeader("X-Trace-ID")).doesNotContain("privateValue");
      });
      String id=res.getHeader("X-Trace-ID"),request=res.getHeader("X-Request-ID");
      assertThat(id).isNotBlank().isNotEqualTo(request);assertThat(request).isNotBlank();
      assertThat(read("access")).contains("traceId="+id+" requestId="+request+" userId=37","status="+status+" ms=","slow=true","route=/api/test/{id}").doesNotContain("privateValue");
      assertThat(read("app")).contains(id).doesNotContain("privateValue");assertThat(MDC.get("traceId")).isNull();
    }
    assertThat(read("error")).contains("cause=java.lang.NullPointerException","RuntimeLoggingTest.","status=500").doesNotContain("status=409","privateValue");
    assertThat(read("app")).contains("sqlState=23000 vendorCode=1062");
  }

  @Test void notificationWriteDisconnectIsNotAnInternalError()throws Exception{
    start();
    var filter=new AccessFilter(2000);
    var handler=new ApiExceptionHandler();
    var req=new MockHttpServletRequest("GET","/api/notifications/stream");
    req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/api/notifications/stream");
    req.setAsyncSupported(true);
    var res=new MockHttpServletResponse();
    filter.doFilter(req,res,(r,s)->{
      s.setContentType("text/event-stream;charset=UTF-8");
      r.startAsync(r,s);
      s.flushBuffer();
    });
    var async=(MockAsyncContext)req.getAsyncContext();
    var failure=new IOException("privateValue");
    for(var listener:async.getListeners())listener.onError(new jakarta.servlet.AsyncEvent(async,failure));
    assertThat(handler.unexpected(failure,req)).isNull();
    async.complete();
    assertThat(read("access")).containsOnlyOnce("event=http").contains("status=200","result=interrupted","sse=true");
    assertThat(read("error")).isEmpty();
    assertThat(read("task")).doesNotContain("response_interrupted");
    var fresh=new MockHttpServletRequest("GET","/api/notifications/stream");
    fresh.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,"/api/notifications/stream");
    filter.doFilter(fresh,new MockHttpServletResponse(),(r,s)->{
      s.setContentType("text/event-stream");
      assertThat(handler.unexpected(failure,fresh).getStatusCode().value()).isEqualTo(500);
    });
    assertThat(read("error")).containsOnlyOnce("event=request_failed").doesNotContain("privateValue");
  }

  @Test void concurrentRequestsRestoreWorkerContext()throws Exception{
    start();var pool=Executors.newFixedThreadPool(4);var nested=Executors.newSingleThreadExecutor();
    try{
      var ids=ConcurrentHashMap.<String>newKeySet();var requests=new ArrayList<Future<?>>();
      for(int i=0;i<40;i++){
        String user=String.valueOf(i);
        requests.add(pool.submit(()->{
          var res=new MockHttpServletResponse();
          new AccessFilter(2000).doFilter(new MockHttpServletRequest("GET","/api/test"),res,(r,s)->{
            Trace.bind("userId",user);String id=MDC.get("traceId");assertThat(ids.add(id)).isTrue();
            nested.execute(Trace.wrap(()->Events.info("worker","child")));
            assertThat(res.getHeader("X-Trace-ID")).isEqualTo(id);
          });
          assertThat(MDC.get("userId")).isNull();return null;
        }));
      }
      for(var request:requests)request.get(10,TimeUnit.SECONDS);
      assertThat(nested.submit(()->MDC.get("traceId")).get()).isNull();
      var children=read("task");assertThat(children.lines()).hasSize(40);
      for(String line:read("access").lines().toList())assertThat(children).contains(line.substring(line.indexOf("traceId="),line.indexOf(" class=")) + " class=");
      var recurring=Trace.independent(()->ids.add(MDC.get("traceId")));recurring.run();recurring.run();assertThat(ids).hasSize(42);
    }finally{pool.shutdownNow();nested.shutdownNow();}
  }

  @Test void sseDisconnectDoesNotCancelGenerationAndIsReportedOnce()throws Exception{
    start();var emitter=new SseEmitter(){@Override public void send(SseEventBuilder b)throws IOException{throw new IOException("privateValue");}};
    var task=new GenerationTask("t",1,"c","u","m",null,null,null,false,emitter);
    task.event("delta","privateValue");task.detach("timeout",null);
    assertThat(task.detached()).isTrue();assertThat(task.control.cancelled()).isFalse();
    task.cancel();assertThat(task.control.cancelled()).isTrue();
    assertThat(read("ai")).containsOnlyOnce("event=sse_detached").contains("continuing=true").doesNotContain("generation_failed","privateValue");
    var req=new MockHttpServletRequest("GET","/api/chat/stream");req.setAsyncSupported(true);var res=new MockHttpServletResponse();
    new AccessFilter(0).doFilter(req,res,(r,s)->{s.setContentType("text/event-stream");r.startAsync(r,s);});
    assertThat(read("access")).isEmpty();req.getAsyncContext().complete();
    assertThat(read("access")).containsOnlyOnce("event=http").contains("result=success","slow=false sse=true",res.getHeader("X-Trace-ID"));
  }

  @Test void dateRolloverAndExpiryAreRestrictedToRuntimeArchives()throws Exception{
    var archive=Files.createDirectory(dir.resolve("archive"));var yesterday=LocalDate.now().minusDays(1);
    var old=Files.createFile(archive.resolve("studyflow-app.2001-01-01.0.log.gz"));
    var expired=Files.createFile(archive.resolve("studyflow-app."+LocalDate.now().minusDays(5)+".0.log.gz"));
    var retained=Files.createFile(archive.resolve("studyflow-app."+LocalDate.now().minusDays(4)+".0.log.gz"));
    Files.writeString(path("task"),"expired before restart");
    Files.setLastModifiedTime(path("task"),FileTime.from(LocalDate.now().minusDays(5).atStartOfDay(ZoneId.systemDefault()).toInstant()));
    var other=Files.createFile(archive.resolve("business.2001-01-01.0.log.gz"));
    Files.writeString(path("security"),"previous day");
    Files.setLastModifiedTime(path("security"),FileTime.from(yesterday.atStartOfDay(ZoneId.systemDefault()).toInstant()));
    start();assertThat(old).doesNotExist();assertThat(other).exists();
    assertThat(expired).doesNotExist();assertThat(read("task")).isEmpty();
    var rolled=archive.resolve("studyflow-security."+yesterday+".0.log.gz");
    await().ignoreExceptions().untilAsserted(()->{
      try(var in=new GZIPInputStream(Files.newInputStream(rolled))){assertThat(new String(in.readAllBytes())).isEqualTo("previous day");}
    });
    assertThat(retained).exists();
    assertThat(archive.resolve("studyflow-task."+LocalDate.now().minusDays(5)+".0.log.gz")).doesNotExist();
  }

  @Test void sizeRollsAndArchiveBudgetRemovesOlderFiles()throws Exception{
    var archive=Files.createDirectory(dir.resolve("archive"));
    for(int n=1;n<=4;n++)Files.write(archive.resolve("studyflow-ai."+LocalDate.now().minusDays(n)+".0.log.gz"),new byte[900]);
    start(dir,"1KB","12KB");
    await().untilAsserted(()->{try(var entries=Files.list(archive)){assertThat(entries.count()).isLessThanOrEqualTo(2);}});
    for(int i=0;i<12;i++)Events.info("chat","test","callId",Trace.id());
    await().untilAsserted(()->assertThat(archive.resolve("studyflow-ai."+LocalDate.now()+".0.log.gz")).exists());
    assertThat(read("ai")).contains("event=test");
  }

  @Test @ExtendWith(OutputCaptureExtension.class)
  void unavailableDirectoryDoesNotBreakBusiness(CapturedOutput output)throws Exception{
    Path blocked=Files.writeString(dir.resolve("not-a-directory"),"unchanged");
    start(blocked,"50MB","1GB");Events.error("task","failure",new IOException());
    assertThat(Files.readString(blocked)).isEqualTo("unchanged");
    assertThat(output.getAll()).doesNotContain("file_output_degraded","event=failure");
  }
}
