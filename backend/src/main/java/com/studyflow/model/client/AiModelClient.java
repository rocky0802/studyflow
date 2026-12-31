package com.studyflow.model.client;

import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.dto.ModelDtos.RemoteModel;
import java.util.List;
import java.util.function.Consumer;

public interface AiModelClient {
  record Function(String name,String arguments) {}
  record ToolCall(String id,String type,Function function) {}
  record Definition(String name,String description,java.util.Map<String,Object> parameters) {}
  @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
  record Turn(String role, String content,
      @com.fasterxml.jackson.annotation.JsonProperty("tool_calls") List<ToolCall> calls,
      @com.fasterxml.jackson.annotation.JsonProperty("tool_call_id") String callId) {
    public Turn(String role,String content){this(role,content,null,null);}
  }
  record Usage(Integer promptTokens, Integer completionTokens, Integer totalTokens, Integer reasoningTokens) {}
  record ChatInput(String model, List<Turn> messages, Double temperature, Double topP, int maxTokens,List<String> imageUrls,String effort,boolean summary,String reasoningParameter,List<Definition> tools) {
    public ChatInput(String model,List<Turn> messages,Double temperature,Double topP,int maxTokens,List<String> urls,String effort,boolean summary,String parameter){this(model,messages,temperature,topP,maxTokens,urls,effort,summary,parameter,List.of());}
    public ChatInput(String model,List<Turn> messages,Double temperature,Double topP,int maxTokens,List<String> urls,String effort,boolean summary){this(model,messages,temperature,topP,maxTokens,urls,effort,summary,null);}
    public ChatInput(String model,List<Turn> messages,Double temperature,Double topP,int maxTokens,List<String> urls){
      this(model,messages,temperature,topP,maxTokens,urls,null,false);
    }
    public ChatInput(String model,List<Turn> messages,Double temperature,Double topP,int maxTokens) {
      this(model,messages,temperature,topP,maxTokens,List.of());
    }
  }
  record ChatOutput(String content, String reasoning, Usage usage, String finishReason,List<ToolCall> calls) {
    public ChatOutput(String content,String reasoning,Usage usage,String finishReason){this(content,reasoning,usage,finishReason,List.of());}
    public ChatOutput(String content,String reasoning,Usage usage) { this(content,reasoning,usage,""); }
    public void checkComplete() { checkFinish(finishReason); }
    // Check after delivering any partial answer. A one-token connection probe is not a generation.
    public static void checkFinish(String reason) {
      String error=switch(reason) {
        case "length" -> "已达到输出 Token 上限，请降低思考强度或调高模型的最大输出 Token 后重新生成";
        case "content_filter" -> "上游模型过滤了回复，请调整问题后重试";
        case "insufficient_system_resource", "aborted" -> "上游模型中止了生成，请稍后重试";
        default -> null;
      };
      if(error!=null) throw new UpstreamException(null,"INCOMPLETE_RESPONSE",error);
    }
  }
  record Chunk(String content, String reasoning, Usage usage,List<ToolCall> calls) {
    public Chunk(String content,String reasoning,Usage usage){this(content,reasoning,usage,List.of());}
  }
  boolean supports(String endpointType);
  List<RemoteModel> listModels(AiProvider provider, CallControl control);
  ChatOutput chat(AiProvider provider, ChatInput input, CallControl control);
  void streamChat(AiProvider provider, ChatInput input, CallControl control, Consumer<Chunk> onChunk);
  default void testConnection(AiProvider p, CallControl c) { listModels(p,c); }
  default void testModel(AiProvider p, String model, CallControl c) { chat(p, new ChatInput(model,List.of(new Turn("user","Reply OK")),null,null,1),c); }
}
