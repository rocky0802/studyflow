package com.studyflow.logging;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.web.server.PortInUseException;
import static org.assertj.core.api.Assertions.assertThat;

class StartupLoggingTest {
  @TempDir Path dir;

  // Separate JVMs exercise real Boot logging initialization and shutdown without resetting the suite's Logback context.
  public static class Probe {
    public static void main(String[] args){
      var app=new SpringApplication(Probe.class);
      app.setWebApplicationType(WebApplicationType.NONE);
      if(Boolean.getBoolean("probe.fail"))app.addInitializers(ctx->{
        throw new IllegalStateException("privateValue",new PortInUseException(8080));
      });
      try(var context=app.run(args)){
        Events.info("worker","test_task_ok");
        Events.warn("worker","test_task_retry",new IllegalStateException("privateValue"));
        Events.error("worker","test_task_failed",new IllegalArgumentException("privateValue"));
        LoggerFactory.getLogger(Probe.class).error("privateValue",new UnsupportedOperationException("privateValue"));
      }catch(IllegalStateException e){
        if(!Boolean.getBoolean("probe.fail"))throw e;
      }
    }
  }

  private record Console(String out,String err){}

  private Console run(boolean fail,String level)throws Exception{
    Path stdout=dir.resolve("stdout.txt"),stderr=dir.resolve("stderr.txt");
    var process=new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),
        "-Dfile.encoding=UTF-8","-Dprobe.fail="+fail,"-cp",System.getProperty("java.class.path"),Probe.class.getName(),
        "--studyflow.logging.directory="+dir,"--studyflow.logging.level=INFO","--studyflow.logging.startup-console-level="+level)
        .redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start();
    try{
      assertThat(process.waitFor(30,TimeUnit.SECONDS)).isTrue();
      var console=new Console(Files.readString(stdout),Files.readString(stderr));
      assertThat(process.exitValue()).as(console.toString()).isZero();
      return console;
    }finally{process.destroyForcibly();}
  }

  @Test void startupAndRuntimeFailuresReachConsoleAndFiles()throws Exception{
    var success=run(false,"INFO");
    assertThat(success.out()).containsOnlyOnce("正在启动").containsOnlyOnce("启动成功").doesNotContain("test_task","event=");
    assertThat(success.err()).containsOnlyOnce("event=test_task_retry").containsOnlyOnce("event=test_task_failed")
        .contains("exception=java.lang.IllegalArgumentException","cause=java.lang.UnsupportedOperationException","traceId=")
        .doesNotContain("privateValue","event=test_task_ok");
    var failure=run(true,"INFO");
    assertThat(failure.out()).containsOnlyOnce("正在启动").containsOnlyOnce("启动失败").contains("端口 8080 已被占用")
        .doesNotContain("启动成功","privateValue","event=");
    assertThat(failure.err()).containsOnlyOnce("event=application_failed").contains("port=8080","cause=org.springframework.boot.web.server.PortInUseException")
        .doesNotContain("privateValue");
    String app=Files.readString(dir.resolve("studyflow-app.log"));
    assertThat(app).containsSubsequence("event=application_starting","event=application_ready","result=success",
        "event=application_starting","event=application_failed","result=failed").doesNotContain("privateValue");
    assertThat(Files.readString(dir.resolve("studyflow-error.log"))).containsOnlyOnce("event=application_failed")
        .contains("IllegalStateException","event=test_task_failed").doesNotContain("privateValue","application_ready");
    assertThat(Files.readString(dir.resolve("studyflow-task.log"))).contains("event=test_task_ok","event=test_task_retry","event=test_task_failed");
  }

  @Test void disablingStartupSummaryDoesNotHideFailureDiagnostics()throws Exception{
    var failure=run(true,"OFF");
    assertThat(failure.out()).doesNotContain("StudyFlow","event=");
    assertThat(failure.err()).contains("event=application_failed","port=8080").doesNotContain("privateValue");
    assertThat(Files.readString(dir.resolve("studyflow-app.log"))).contains("event=application_failed");
  }
}
