package com.studyflow.chat.dto;

import com.studyflow.chat.entity.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ChatDtos {
  private ChatDtos() {}
  public record ConversationRequest(@Size(max=200) String title,String modelConfigId,@Size(max=8000) String systemPrompt,Boolean pinned) {}
  public record ConversationView(String id,String title,String modelConfigId,String systemPrompt,boolean pinned,String activeJobId,Instant createdAt,Instant updatedAt) {
    public static ConversationView from(Conversation c) { return new ConversationView(c.id(),c.title(),c.modelConfigId(),c.systemPrompt(),c.pinned(),c.activeJobId(),c.createdAt(),c.updatedAt()); }
  }
  public record Page<T>(List<T> items,long total,int page,int pageSize) {}
  public record CompletionRequest(@NotBlank String conversationId,String modelConfigId,
      @NotBlank @Size(max=32000) String content,@Size(max=8000) String systemPrompt,
      @DecimalMin("0") @DecimalMax("2") Double temperature,@DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(1) @Max(32768) Integer maxTokens) {}
  public record RegenerateRequest(@NotBlank String conversationId,String modelConfigId) {}
  public record EditRequest(@NotBlank @Size(max=32000) String content,String modelConfigId) {}
  public record StopRequest(@NotBlank String taskId) {}
  public record CompletionResult(String conversationId,String taskId,ChatMessage message) {}
  public record StartEvent(String conversationId,String taskId,String userMessageId,String messageId) {}
}
