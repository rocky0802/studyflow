package com.studyflow.model.client;

import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.dto.ModelDtos.RemoteModel;
import java.util.List;
import java.util.function.Consumer;

public interface AiModelClient {
  record Turn(String role, String content) {}
  record Usage(Integer promptTokens, Integer completionTokens, Integer totalTokens) {}
  record ChatInput(String model, List<Turn> messages, Double temperature, Double topP, int maxTokens) {}
  record ChatOutput(String content, String reasoning, Usage usage) {}
  record Chunk(String content, String reasoning, Usage usage) {}
  boolean supports(String endpointType);
  List<RemoteModel> listModels(AiProvider provider, CallControl control);
  ChatOutput chat(AiProvider provider, ChatInput input, CallControl control);
  void streamChat(AiProvider provider, ChatInput input, CallControl control, Consumer<Chunk> onChunk);
  default void testConnection(AiProvider p, CallControl c) { listModels(p,c); }
  default void testModel(AiProvider p, String model, CallControl c) { chat(p, new ChatInput(model,List.of(new Turn("user","Reply OK")),null,null,1),c); }
}
