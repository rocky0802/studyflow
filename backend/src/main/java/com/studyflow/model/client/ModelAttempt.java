package com.studyflow.model.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.logging.Events;
import com.studyflow.logging.Trace;
import com.studyflow.model.entity.AiProvider;
import java.util.Map;
import java.util.concurrent.CancellationException;
import org.slf4j.event.Level;

/** One transport invocation. Never retain a request body, prompt or output. */
final class ModelAttempt {
  final long start=System.nanoTime();
  final String id=Trace.id(),protocol,provider,providerId,effort;
  final Object model,sentEffort;
  final boolean stream;
  String phase="endpoint",upstreamId;
  Long firstMs;
  Number input,output,total,reasoning;

  ModelAttempt(AiProvider p,String resource,Object body,String multipartModel,String requested) {
    protocol=resource;provider=p.providerType();providerId=p.id();effort=requested;
    Map<?,?> data=body instanceof Map<?,?> m?m:Map.of();
    model=multipartModel==null?data.get("model"):multipartModel;
    stream=Boolean.TRUE.equals(data.get("stream"));
    sentEffort=data.get("reasoning") instanceof Map<?,?> r?r.get("effort"):data.get("reasoning_effort");
  }
  void observe(String content,String summary,AiModelClient.Usage usage){
    if(firstMs==null&&((content!=null&&!content.isBlank())||(summary!=null&&!summary.isBlank())))firstMs=Events.ms(start);
    if(usage!=null){input=usage.promptTokens();output=usage.completionTokens();total=usage.totalTokens();reasoning=usage.reasoningTokens();}
  }
  private static Long count(JsonNode usage,String... keys){
    for(String key:keys){var n=usage.path(key);if(n.isIntegralNumber()&&n.canConvertToLong()&&n.longValue()>=0)return n.longValue();}
    return null;
  }
  void usage(JsonNode root){
    if(root==null||!root.path("usage").isObject())return;
    var u=root.path("usage");input=count(u,"input_tokens","prompt_tokens");output=count(u,"output_tokens","completion_tokens");total=count(u,"total_tokens");
    reasoning=count(u.path("output_tokens_details"),"reasoning_tokens");
    if(reasoning==null)reasoning=count(u.path("completion_tokens_details"),"reasoning_tokens");
    if(reasoning==null)reasoning=count(u,"reasoning_tokens");
  }
  void finish(Integer status,Throwable error){
    boolean cancelled=error instanceof CancellationException;
    Level level=error==null||cancelled?Level.INFO:error instanceof UpstreamException?Level.WARN:Level.ERROR;
    Events.write(AiHttpTransport.class,level,"model","model_call",cancelled?null:error,
        "callId",id,"attempt",1,"provider",provider,"providerId",providerId,"model",model,"protocol",protocol,"stream",stream,
        "effort",effort,"sentEffort",sentEffort,"status",status,"upstreamId",upstreamId,"firstMs",firstMs,"ms",Events.ms(start),
        "phase",phase,"result",cancelled?"cancelled":error==null?"response_received":"failed",
        "inputTokens",input,"outputTokens",output,"totalTokens",total,"reasoningTokens",reasoning);
  }
}
