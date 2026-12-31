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
    var input=new ArrayList<Object>();
    for(Object item:multimodal(in,true)) {
      if(item instanceof Turn turn && "tool".equals(turn.role())) {
        input.add(Map.of("type","function_call_output","call_id",turn.callId(),"output",turn.content()));
      } else if(item instanceof Turn turn && turn.calls()!=null) {
        if(!turn.content().isBlank())input.add(new Turn("assistant",turn.content()));
        for(var call:turn.calls())input.add(Map.of("type","function_call","call_id",call.id(),"name",call.function().name(),"arguments",call.function().arguments()));
      } else input.add(item);
    }
    body.put("model",in.model());body.put("input",input);if(in.maxTokens()>0)body.put("max_output_tokens",in.maxTokens());body.put("stream",stream);body.put("store",false);
    if(!in.tools().isEmpty()) {
      body.put("tools",in.tools().stream().map(d->Map.of("type","function","name",d.name(),"description",d.description(),"parameters",d.parameters(),"strict",false)).toList());
      body.put("tool_choice","auto");
    }
    body.putAll(ReasoningParameters.of(in,"openai-responses"));
    putSampling(body,in);
    return body;
  }
  @Override public ChatOutput chat(AiProvider p,ChatInput in,CallControl c) {
    return http.execute(p,"responses",request(in,false),c.metadata(in.model(),in.effort()),input->{
      JsonNode root=http.readJson(input);checkError(root);
      String finish=switch(root.path("status").asText()) {
        case "completed" -> "";
        case "incomplete" -> incompleteReason(root);
        default -> throw new UpstreamException(null,"INCOMPLETE_RESPONSE","上游 Responses 请求未完整完成");
      };
      StringBuilder content=new StringBuilder(),summary=new StringBuilder();
      for(JsonNode item:root.path("output")) {
        if("message".equals(item.path("type").asText())) for(JsonNode part:item.path("content")) if("output_text".equals(part.path("type").asText())) content.append(text(part,"text"));
        if("reasoning".equals(item.path("type").asText())) for(JsonNode part:item.path("summary")) if("summary_text".equals(part.path("type").asText())) summary.append(text(part,"text"));
      }
      return new ChatOutput(content.toString(),summary.toString(),responseUsage(root.path("usage")),finish,new Functions(in).finish(root));
    });
  }
  @Override public void streamChat(AiProvider p,ChatInput in,CallControl c,Consumer<Chunk> consumer) {
    http.execute(p,"responses",request(in,true),c.metadata(in.model(),in.effort()),input->{
      boolean[] done={false};
      var calls=new Functions(in);
      SseParser.parse(input,(event,data)->{
        c.check(); if(done[0]) return;
        JsonNode root=http.parse(data);String type=root.path("type").asText(event);
        switch(type) {
          case "response.output_text.delta" -> c.emit(consumer,new Chunk(text(root,"delta"),"",null));
          case "response.reasoning_summary_text.delta" -> c.emit(consumer,new Chunk("",text(root,"delta"),null));
          case "response.output_item.added", "response.output_item.done" -> {
            calls.item(root.path("output_index").asInt(-1),root.path("item"));c.streamProgress();
          }
          case "response.function_call_arguments.delta", "response.function_call_arguments.done" -> {
            calls.arguments(root,type.endsWith("delta"));c.streamProgress();
          }
          case "response.completed" -> {
            var response=root.path("response");
            c.emit(consumer,new Chunk("","",responseUsage(response.path("usage")),calls.finish(response)));done[0]=true;
          }
          case "response.incomplete" -> ChatOutput.checkFinish(incompleteReason(root.path("response")));
          case "response.failed", "error" -> throw new UpstreamException(null,"UPSTREAM_ERROR","上游 Responses 生成未完成，已保留部分内容");
          default -> { /* lifecycle / heartbeat events */ }
        }
      });
      c.check();if(!done[0]) throw new UpstreamException(null,"TRUNCATED_STREAM","上游流连接中断，已保留部分内容");return null;
    });
  }
  // The final item and the completed response repeat the deltas as snapshots.
  private static final class Functions {
    private static final class Part { String id="",name="";StringBuilder args=new StringBuilder(); }
    private final Map<Integer,Part> parts=new TreeMap<>();
    private final boolean enabled;
    Functions(ChatInput input){enabled=!input.tools().isEmpty();}
    private UpstreamException invalid(){return new UpstreamException(null,"INVALID_TOOL_CALL","Responses 工具调用缺失、冲突或超出限制");}
    private Part part(int i){
      if(!enabled||i<0||i>1024||(!parts.containsKey(i)&&parts.size()>=20))throw invalid();
      return parts.computeIfAbsent(i,k->new Part());
    }
    void item(int i,JsonNode node){
      if(!"function_call".equals(text(node,"type")))return;
      var p=part(i);String id=text(node,"call_id"),name=text(node,"name");
      if(!p.id.isEmpty()&&!id.isEmpty()&&!p.id.equals(id)||!p.name.isEmpty()&&!name.isEmpty()&&!p.name.equals(name))throw invalid();
      if(!id.isEmpty())p.id=id;
      if(!name.isEmpty())p.name=name;
      if(node.hasNonNull("arguments"))arguments(p,node.get("arguments"),false);
    }
    void arguments(JsonNode root,boolean delta){arguments(part(root.path("output_index").asInt(-1)),root.path(delta?"delta":"arguments"),delta);}
    void arguments(Part p,JsonNode value,boolean delta){
      if(!value.isTextual())throw invalid();
      String s=value.textValue();
      if(!delta){if(!s.startsWith(p.args.toString()))throw invalid();p.args.setLength(0);}
      if(p.args.length()+s.length()>64000)throw invalid();
      p.args.append(s);
    }
    List<ToolCall> finish(JsonNode response){
      int i=0;for(var node:response.path("output"))item(i++,node);
      var ids=new HashSet<String>();var result=new ArrayList<ToolCall>();
      for(var p:parts.values()){
        if(!p.id.matches("[a-zA-Z0-9_.:-]{1,256}")||!ids.add(p.id)||!p.name.matches("[a-zA-Z0-9_-]{1,64}")||p.args.isEmpty())throw invalid();
        result.add(new ToolCall(p.id,"function",new Function(p.name,p.args.toString())));
      }
      return result;
    }
  }
  private String incompleteReason(JsonNode response) {
    return switch(response.at("/incomplete_details/reason").asText()) {
      case "max_output_tokens" -> "length";
      case "content_filter" -> "content_filter";
      default -> throw new UpstreamException(null,"INCOMPLETE_RESPONSE","上游 Responses 请求未完整完成");
    };
  }
  private Usage responseUsage(JsonNode value) {
    return value.isObject()?new Usage(number(value,"input_tokens"),number(value,"output_tokens"),
        number(value,"total_tokens"),reasoningTokens(value,"output_tokens_details")):null;
  }
}
