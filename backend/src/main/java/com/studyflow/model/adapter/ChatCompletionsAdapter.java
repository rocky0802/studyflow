package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.dto.ModelDtos.RemoteModel;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.Consumer;

@Component
public class ChatCompletionsAdapter implements AiModelClient {
  protected final AiHttpTransport http;
  public ChatCompletionsAdapter(AiHttpTransport http) { this.http=http; }
  public boolean supports(String type) { return "openai-chat-completions".equals(type); }
  public List<RemoteModel> listModels(AiProvider p, CallControl c) {
    return http.execute(p,"models",null,c,input->{
      JsonNode root=http.readJson(input);
      if(!root.path("data").isArray()) throw new UpstreamException(null,"INVALID_RESPONSE","模型发现接口未返回标准模型列表，可手动添加");
      Map<String,RemoteModel> unique=new LinkedHashMap<>();
      for(JsonNode item:root.path("data")) {
        String id=item.path("id").asText("");
        if(!id.isBlank() && id.length()<=200) unique.putIfAbsent(id,new RemoteModel(id,item.path("owned_by").asText("")));
        if(unique.size()>=5000) break;
      }
      return new ArrayList<>(unique.values());
    });
  }
  protected Map<String,Object> body(ChatInput in, boolean stream) {
    Map<String,Object> body=new LinkedHashMap<>();
    body.put("model",in.model()); body.put("messages",in.messages()); body.put("max_tokens",in.maxTokens());body.put("stream",stream);
    if(in.temperature()!=null) body.put("temperature",in.temperature());
    if(in.topP()!=null) body.put("top_p",in.topP());
    if(stream) body.put("stream_options",Map.of("include_usage",true));
    return body;
  }
  public ChatOutput chat(AiProvider p, ChatInput in, CallControl c) {
    return http.execute(p,"chat/completions",body(in,false),c,input->{
      JsonNode root=http.readJson(input); checkError(root);
      JsonNode message=root.path("choices").path(0).path("message");
      if(message.isMissingNode() || message.path("tool_calls").isArray()) throw new UpstreamException(null,"UNSUPPORTED_RESPONSE","上游未返回文本回复；本接口不执行工具调用");
      return new ChatOutput(text(message,"content"),"",usage(root.path("usage")));
    });
  }
  public void streamChat(AiProvider p, ChatInput in, CallControl c, Consumer<Chunk> onChunk) {
    http.execute(p,"chat/completions",body(in,true),c,input->{
      boolean[] done={false};
      SseParser.parse(input,(event,data)->{
        c.check(); if(done[0]) return;
        if("[DONE]".equals(data.trim())) { done[0]=true;return; }
        JsonNode root=http.parse(data); checkError(root);
        JsonNode delta=root.path("choices").path(0).path("delta");
        if(delta.has("tool_calls")) throw new UpstreamException(null,"UNSUPPORTED_RESPONSE","当前聊天尚未启用工具调用");
        // Hidden chain-of-thought / reasoning_content is deliberately not forwarded.
        onChunk.accept(new Chunk(text(delta,"content"),"",usage(root.path("usage"))));
      });
      c.check();
      if(!done[0]) throw new UpstreamException(null,"TRUNCATED_STREAM","上游流连接中断，已保留收到的部分回复");
      return null;
    });
  }
  protected void checkError(JsonNode root) { if(root==null || root.has("error")) throw new UpstreamException(null,"UPSTREAM_ERROR","上游模型报告生成错误，请检查模型权限与参数"); }
  protected static String text(JsonNode node,String key) { return node.path(key).isTextual()?node.path(key).asText():""; }
  protected static Integer number(JsonNode node,String key) { return node.path(key).isIntegralNumber() && node.path(key).canConvertToInt() && node.path(key).asInt()>=0 ? node.path(key).asInt():null; }
  protected Usage usage(JsonNode value) { return value.isObject()?new Usage(number(value,"prompt_tokens"),number(value,"completion_tokens"),number(value,"total_tokens")):null; }
}
