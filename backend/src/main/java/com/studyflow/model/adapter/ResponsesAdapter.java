package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.Consumer;

/** Responses has a separate payload and event grammar; model discovery shares the standard /models endpoint. */
@Component
public class ResponsesAdapter extends ChatCompletionsAdapter {
  public ResponsesAdapter(AiHttpTransport http) { super(http); }
  @Override public boolean supports(String type) { return "openai-responses".equals(type); }
  private Map<String,Object> request(ChatInput in,boolean stream) {
    Map<String,Object> body=new LinkedHashMap<>();
    body.put("model",in.model());body.put("input",in.messages());body.put("max_output_tokens",in.maxTokens());body.put("stream",stream);body.put("store",false);
    if(in.temperature()!=null) body.put("temperature",in.temperature());
    if(in.topP()!=null) body.put("top_p",in.topP());
    return body;
  }
  @Override public ChatOutput chat(AiProvider p,ChatInput in,CallControl c) {
    return http.execute(p,"responses",request(in,false),c,input->{
      JsonNode root=http.readJson(input);checkError(root);
      if(!"completed".equals(root.path("status").asText())) throw new UpstreamException(null,"INCOMPLETE_RESPONSE","上游 Responses 请求未完整完成");
      StringBuilder content=new StringBuilder(),summary=new StringBuilder();
      for(JsonNode item:root.path("output")) {
        if("message".equals(item.path("type").asText())) for(JsonNode part:item.path("content")) if("output_text".equals(part.path("type").asText())) content.append(text(part,"text"));
        if("reasoning".equals(item.path("type").asText())) for(JsonNode part:item.path("summary")) if("summary_text".equals(part.path("type").asText())) summary.append(text(part,"text"));
      }
      return new ChatOutput(content.toString(),summary.toString(),responseUsage(root.path("usage")));
    });
  }
  @Override public void streamChat(AiProvider p,ChatInput in,CallControl c,Consumer<Chunk> consumer) {
    http.execute(p,"responses",request(in,true),c,input->{
      boolean[] done={false};
      SseParser.parse(input,(event,data)->{
        c.check(); if(done[0]) return;
        JsonNode root=http.parse(data);String type=root.path("type").asText(event);
        switch(type) {
          case "response.output_text.delta" -> consumer.accept(new Chunk(text(root,"delta"),"",null));
          case "response.reasoning_summary_text.delta" -> consumer.accept(new Chunk("",text(root,"delta"),null));
          case "response.completed" -> { consumer.accept(new Chunk("","",responseUsage(root.path("response").path("usage"))));done[0]=true; }
          case "response.failed", "response.incomplete", "error" -> throw new UpstreamException(null,"UPSTREAM_ERROR","上游 Responses 生成未完成，已保留部分内容");
          default -> { /* lifecycle / heartbeat events */ }
        }
      });
      c.check();if(!done[0]) throw new UpstreamException(null,"TRUNCATED_STREAM","上游流连接中断，已保留部分内容");return null;
    });
  }
  private Usage responseUsage(JsonNode value) { return value.isObject()?new Usage(number(value,"input_tokens"),number(value,"output_tokens"),number(value,"total_tokens")):null; }
}
