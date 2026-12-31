package com.studyflow.chat.dto;

import com.studyflow.chat.entity.*;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import com.studyflow.knowledge.dto.KnowledgeRequests.Selection;
import com.studyflow.knowledge.vo.KnowledgeViews.Citation;

public final class ChatDtos {
  private ChatDtos() {}
  public record ConversationRequest(@Size(max=200) String title,String modelConfigId,@Size(max=8000) String systemPrompt,Boolean pinned) {}
  public record ConversationView(String id,String title,String modelConfigId,String systemPrompt,boolean pinned,String activeJobId,Instant createdAt,Instant updatedAt) {
    public static ConversationView from(Conversation c) { return new ConversationView(c.id(),c.title(),c.modelConfigId(),c.systemPrompt(),c.pinned(),c.activeJobId(),c.createdAt(),c.updatedAt()); }
  }
  public record Page<T>(List<T> items,long total,int page,int pageSize) {}
  public record CompletionRequest(@Size(min=1,max=36) String conversationId,String modelConfigId,
      @Size(max=32000) String content,@Size(max=8000) String systemPrompt,
      @DecimalMin("0") @DecimalMax("2") Double temperature,@DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(1) @Max(32768) Integer maxTokens, boolean skipLearningProfile,@Size(max=20) List<@NotBlank String> attachmentIds,
      @jakarta.validation.Valid Selection knowledge,String reasoningEffort,boolean webSearch,@Min(256) @Max(2000000) Integer contextWindow,
      @Pattern(regexp="normal|auto|agent") String agentMode) {
    public CompletionRequest(String conversationId,String modelConfigId,String content,String systemPrompt,Double temperature,Double topP,Integer maxTokens,boolean skip,List<String> attachments,Selection selection,String effort,boolean webSearch,Integer window){
      this(conversationId,modelConfigId,content,systemPrompt,temperature,topP,maxTokens,skip,attachments,selection,effort,webSearch,window,null);
    }
    public CompletionRequest(String conversationId,String modelConfigId,String content,String systemPrompt,Double temperature,Double topP,Integer maxTokens,boolean skip,List<String> attachments,Selection selection,String effort,boolean webSearch){
      this(conversationId,modelConfigId,content,systemPrompt,temperature,topP,maxTokens,skip,attachments,selection,effort,webSearch,null);
    }
    public CompletionRequest(String conversationId,String modelConfigId,String content,String systemPrompt,Double temperature,Double topP,Integer maxTokens,boolean skip,List<String> attachments,Selection selection){
      this(conversationId,modelConfigId,content,systemPrompt,temperature,topP,maxTokens,skip,attachments,selection,null,false,null);
    }
    public CompletionRequest(String conversationId,String modelConfigId,String content,String systemPrompt,Double temperature,Double topP,Integer maxTokens,boolean skip,List<String> attachments) {
      this(conversationId,modelConfigId,content,systemPrompt,temperature,topP,maxTokens,skip,attachments,null);
    }
    public CompletionRequest(String conversationId,String modelConfigId,String content,String systemPrompt,Double temperature,Double topP,Integer maxTokens,boolean skip) {
      this(conversationId,modelConfigId,content,systemPrompt,temperature,topP,maxTokens,skip,List.of());
    }
  }
  public record RegenerateRequest(@NotBlank String conversationId,String modelConfigId,String reasoningEffort,boolean webSearch,
      @DecimalMin("0") @DecimalMax("2") Double temperature,@DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(256) @Max(2000000) Integer contextWindow,@Min(1) @Max(32768) Integer maxTokens,@Pattern(regexp="normal|auto|agent") String agentMode) {
    public RegenerateRequest(String conversation,String model){this(conversation,model,null,false,null,null,null,null,null);}
  }
  public record EditRequest(@NotBlank @Size(max=32000) String content,String modelConfigId,String reasoningEffort,boolean webSearch,
      @DecimalMin("0") @DecimalMax("2") Double temperature,@DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(256) @Max(2000000) Integer contextWindow,@Min(1) @Max(32768) Integer maxTokens,@Pattern(regexp="normal|auto|agent") String agentMode) {
    public EditRequest(String content,String model){this(content,model,null,false,null,null,null,null,null);}
  }
  public record StopRequest(@NotBlank String taskId) {}
  public record CompletionResult(String conversationId,String taskId,ChatMessage message,boolean learningProfileApplied,String memoryNotice) {}
  public record StartEvent(String conversationId,String taskId,String userMessageId,String messageId,boolean learningProfileApplied,Selection knowledge,List<Citation> citations,String reasoningEffort,String memoryNotice,String modelName,String modelConfigId,List<com.studyflow.attachment.vo.AttachmentVO> attachments) {}
}
