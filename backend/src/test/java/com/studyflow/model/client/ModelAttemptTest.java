package com.studyflow.model.client;

import ch.qos.logback.classic.*;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.model.entity.AiProvider;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import static org.assertj.core.api.Assertions.assertThat;

class ModelAttemptTest {
  @Test void logsActualUsageOncePerAttemptAndNeverEstimatesMissingFields()throws Exception{
    var logger=(Logger)LoggerFactory.getLogger("runtime.ai."+AiHttpTransport.class.getName());
    var sink=new ListAppender<ILoggingEvent>();sink.start();logger.addAppender(sink);
    var level=logger.getLevel();logger.setLevel(Level.INFO);
    try{
      var provider=new AiProvider("p1",1,"privateValue","compatible","https://example.invalid","privateValue","chat",true,5000,null,null,Map.of(),null);
      var control=new CallControl();var body=Map.of("model","sample","stream",true,"reasoning_effort","max","messages","privateValue");
      var first=control.metadata("sample","xhigh").begin(provider,"chat/completions",body);
      first.phase="http";first.finish(429,UpstreamException.http(429));
      var second=control.begin(provider,"responses",body);
      control.emit(c->{},new AiModelClient.Chunk(" ","",null));assertThat(second.firstMs).isNull();
      for(int i=0;i<2;i++)control.emit(c->{},new AiModelClient.Chunk("privateValue","",new AiModelClient.Usage(12,5,17,0)));
      second.finish(200,null);
      var third=control.begin(provider,"embeddings",body);
      control.usage(new ObjectMapper().readTree("{\"usage\":{\"input_tokens\":0,\"output_tokens\":-1,\"total_tokens\":\"0\"}}"));
      third.finish(200,null);
      assertThat(sink.list).hasSize(3);
      assertThat(sink.list.get(0).getMessage()).contains("phase=http result=failed","status=429","code=UPSTREAM_HTTP_429","effort=xhigh sentEffort=max","inputTokens=UNKNOWN outputTokens=UNKNOWN totalTokens=UNKNOWN reasoningTokens=UNKNOWN");
      assertThat(sink.list.get(1).getMessage()).contains("inputTokens=12 outputTokens=5 totalTokens=17 reasoningTokens=0").doesNotContain("firstMs=UNKNOWN",first.id);
      assertThat(sink.list.get(2).getMessage()).contains("inputTokens=0 outputTokens=UNKNOWN totalTokens=UNKNOWN reasoningTokens=UNKNOWN");
      for(var event:sink.list)assertThat(event.getMessage()).doesNotContain("privateValue");
    }finally{logger.detachAppender(sink);logger.setLevel(level);sink.stop();}
  }
}
