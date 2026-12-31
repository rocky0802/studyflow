package com.studyflow.model.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.model.client.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.router.ModelCatalog;
import com.studyflow.model.dto.ModelDtos.RemoteModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.Consumer;

@Component
public class ChatCompletionsAdapter implements AiModelClient {
  protected final AiHttpTransport http;
  @Value("${studyflow.ai.no-system-role-models:}")
  private Set<String> noSystemRoleModels = Set.of();
  public ChatCompletionsAdapter(AiHttpTransport http) { this.http=http; }
  public boolean supports(String type) { return "openai-chat-completions".equals(type); }
  public List<RemoteModel> listModels(AiProvider p, CallControl c) {
    return http.execute(p,"models",null,c,input->{
      JsonNode root=http.readJson(input);
      if(!root.path("data").isArray()) throw new UpstreamException(null,"INVALID_RESPONSE","模型发现接口未返回标准模型列表，可手动添加");
      Map<String,RemoteModel> unique=new LinkedHashMap<>();
      for(JsonNode item:root.path("data")) {
        String id=item.path("id").asText("");
        if(!id.isBlank() && id.length()<=200) unique.putIfAbsent(id,com.studyflow.model.router.ModelCatalog.discover(item,p.endpointType()));
        if(unique.size()>=5000) break;
      }
      return new ArrayList<>(unique.values());
    });
  }
  protected List<Turn> turns(ChatInput in) {
    var messages = in.messages();
    if (!noSystemRoleModels.contains(in.model()) || messages.size() < 2
        || !"system".equals(messages.get(0).role()) || !"user".equals(messages.get(1).role())) return messages;
    // Downgrade guidance, never promote user data. Do not retry a potentially billable request.
    var compatible = new ArrayList<>(messages.subList(1, messages.size()));
    compatible.set(0, new Turn("user", messages.get(0).content() + "\n\n" + compatible.get(0).content()));
    return compatible;
  }
  protected List<?> multimodal(ChatInput in,boolean responses) {
    var messages=turns(in);
    if(in.imageUrls().isEmpty()) return messages;
    var result=new ArrayList<Object>(messages);
    int index=messages.size()-1;
    while(index>0&&!"user".equals(messages.get(index).role()))index--;
    var last=messages.get(index);
    var parts=new ArrayList<Object>();
    parts.add(Map.of("type",responses?"input_text":"text","text",last.content()));
    for(String url:in.imageUrls()) parts.add(responses?Map.of("type","input_image","image_url",url)
        :Map.of("type","image_url","image_url",Map.of("url",url)));
    result.set(index,Map.of("role","user","content",parts));return result;
  }
  protected Map<String,Object> body(ChatInput in, boolean stream) {
    Map<String,Object> body=new LinkedHashMap<>();
    body.put("model",in.model()); body.put("messages",multimodal(in,false)); body.put("stream",stream);
    if(!in.tools().isEmpty()) {
      body.put("tools",in.tools().stream().map(d->Map.of("type","function","function",d)).toList());
      body.put("tool_choice","auto");
    }
    boolean deepSeek="DEEPSEEK_THINKING".equals(in.reasoningParameter());
    if(stream && (deepSeek || !in.tools().isEmpty())) body.put("stream_options",Map.of("include_usage",true));
    boolean completionLimit=!deepSeek && (in.effort()!=null || ModelCatalog.gptSol(in.model()));
    if(in.maxTokens()>0) body.put(completionLimit?"max_completion_tokens":"max_tokens",in.maxTokens());
    body.putAll(ReasoningParameters.of(in,"openai-chat-completions"));
    putSampling(body,in);
    return body;
  }
  protected static void putSampling(Map<String,Object> body,ChatInput in) {
    if((in.effort()!=null||ModelCatalog.gptSol(in.model())) && !"none".equals(in.effort())) return;
    if(in.temperature()!=null) body.put("temperature",in.temperature());
    if(in.topP()!=null) body.put("top_p",in.topP());
  }
  public ChatOutput chat(AiProvider p, ChatInput in, CallControl c) {
    return http.execute(p,"chat/completions",body(in,false),c.metadata(in.model(),in.effort()),input->{
      JsonNode root=http.readJson(input); checkError(root);
      JsonNode choice=root.path("choices").path(0),message=choice.path("message");
      if(message.isMissingNode()) ChatOutput.checkFinish(text(choice,"finish_reason"));
      if(message.isMissingNode()) throw new UpstreamException(null,"UNSUPPORTED_RESPONSE","上游未返回消息");
      var calls=new Calls(in);
      calls.add(message,false);
      String reason=text(choice,"finish_reason");
      return new ChatOutput(text(message,"content"),"",usage(root.path("usage")),reason,calls.finish(reason));
    });
  }
  public void streamChat(AiProvider p, ChatInput in, CallControl c, Consumer<Chunk> onChunk) {
    http.execute(p,"chat/completions",body(in,true),c.metadata(in.model(),in.effort()),input->{
      boolean[] done={false};
      var calls=new Calls(in);
      String[] reason={""};
      SseParser.parse(input,(event,data)->{
        c.check(); if(done[0]) return;
        if("[DONE]".equals(data.trim())) { done[0]=true;return; }
        JsonNode root=http.parse(data); checkError(root);
        JsonNode choice=root.path("choices").path(0),delta=choice.path("delta");
        if(delta.hasNonNull("tool_calls")){calls.add(delta,true);c.streamProgress();}
        if(choice.hasNonNull("finish_reason"))reason[0]=text(choice,"finish_reason");
        // Hidden chain-of-thought / reasoning_content is deliberately not forwarded.
        c.emit(onChunk,new Chunk(text(delta,"content"),"",usage(root.path("usage"))));
        ChatOutput.checkFinish(text(choice,"finish_reason"));
      });
      c.check();
      if(!done[0]) throw new UpstreamException(null,"TRUNCATED_STREAM","上游流连接中断，已保留收到的部分回复");
      var result=calls.finish(reason[0]);
      if(!result.isEmpty())c.emit(onChunk,new Chunk("","",null,result));
      return null;
    });
  }
  private static final class Calls {
    private final boolean enabled;
    private final Map<Integer,Part> parts=new TreeMap<>();
    private static final class Part {
      String id="",name="";
      final StringBuilder args=new StringBuilder();
    }
    Calls(ChatInput input){enabled=!input.tools().isEmpty();}
    private UpstreamException invalid(){return new UpstreamException(null,"INVALID_TOOL_CALL","上游返回了不完整或未授权的工具调用");}
    void add(JsonNode node,boolean stream){
      if(!node.hasNonNull("tool_calls"))return;
      var list=node.get("tool_calls");
      if(!list.isArray()||list.size()>20)throw invalid();
      int position=0;
      for(var call:list){
        Integer index=stream?number(call,"index"):Integer.valueOf(position++);
        if(!enabled||index==null||index>=20||call.hasNonNull("type")&&!"function".equals(text(call,"type")))throw invalid();
        var p=parts.computeIfAbsent(index,k->new Part());
        var f=call.path("function");
        if(f.hasNonNull("arguments")&&!f.get("arguments").isTextual())throw invalid();
        p.id+=text(call,"id");p.name+=text(f,"name");p.args.append(text(f,"arguments"));
        if(p.id.length()>160||p.name.length()>64||p.args.length()>32000)throw invalid();
      }
    }
    List<ToolCall> finish(String reason){
      if(parts.isEmpty()=="tool_calls".equals(reason))throw invalid();
      var ids=new HashSet<String>();var result=new ArrayList<ToolCall>();
      for(var entry:parts.entrySet()){
        var p=entry.getValue();
        if(entry.getKey()!=result.size()||!p.id.matches("[a-zA-Z0-9_.:-]+")||!ids.add(p.id)||!p.name.matches("[a-zA-Z0-9_-]+"))throw invalid();
        result.add(new ToolCall(p.id,"function",new Function(p.name,p.args.toString())));
      }
      return List.copyOf(result);
    }
  }
  protected void checkError(JsonNode root) { if(root==null || root.hasNonNull("error")) throw new UpstreamException(null,"UPSTREAM_ERROR","上游模型报告生成错误，请检查模型权限与参数"); }
  protected static String text(JsonNode node,String key) { return node.path(key).isTextual()?node.path(key).asText():""; }
  protected static Integer number(JsonNode node,String key) { return node.path(key).isIntegralNumber() && node.path(key).canConvertToInt() && node.path(key).asInt()>=0 ? node.path(key).asInt():null; }
  protected static Integer reasoningTokens(JsonNode usage,String details) {
    Integer count=number(usage.path(details),"reasoning_tokens");
    return count!=null?count:number(usage,"reasoning_tokens");
  }
  protected Usage usage(JsonNode value) {
    return value.isObject()?new Usage(number(value,"prompt_tokens"),number(value,"completion_tokens"),
        number(value,"total_tokens"),reasoningTokens(value,"completion_tokens_details")):null;
  }
}
