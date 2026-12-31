package com.studyflow.chat.entity;
import java.time.Instant;
import com.studyflow.attachment.vo.AttachmentVO;
import java.util.List;
import com.studyflow.knowledge.dto.KnowledgeRequests.Selection;
import com.studyflow.knowledge.vo.KnowledgeViews.Citation;
public record ChatMessage(String id,String conversationId,String parentMessageId,String role,String content,String reasoningContent,
    String modelConfigId,String modelName,String status,Integer promptTokens,Integer completionTokens,Integer totalTokens,
    String errorMessage,Instant createdAt,Instant updatedAt,MessageType messageType,String imageTaskId,List<AttachmentVO> attachments,Selection knowledge,List<Citation> citations,List<com.studyflow.chat.dto.ChatTools.Source> webSources,String webSearchNotice,
    String reasoningEffort,Integer reasoningTokens,String requestModelId,String requestProtocol,String reasoningParameters,Long firstTextMs,Long elapsedMs) {
  public ChatMessage withKnowledge(Selection selection,List<Citation> sources) {
    return new ChatMessage(id,conversationId,parentMessageId,role,content,reasoningContent,modelConfigId,modelName,status,promptTokens,
        completionTokens,totalTokens,errorMessage,createdAt,updatedAt,messageType,imageTaskId,attachments,selection,sources,webSources,webSearchNotice,reasoningEffort,reasoningTokens,requestModelId,requestProtocol,reasoningParameters,firstTextMs,elapsedMs);
  }
  public ChatMessage withAttachments(List<AttachmentVO> files) {
    return new ChatMessage(id,conversationId,parentMessageId,role,content,reasoningContent,modelConfigId,modelName,status,promptTokens,
        completionTokens,totalTokens,errorMessage,createdAt,updatedAt,messageType,imageTaskId,files,knowledge,citations,webSources,webSearchNotice,reasoningEffort,reasoningTokens,requestModelId,requestProtocol,reasoningParameters,firstTextMs,elapsedMs);
  }
  public enum MessageType { TEXT, IMAGE, FILE, ERROR }
  public ChatMessage(String id,String conversationId,String parentMessageId,String role,String content,String reasoningContent,
      String modelConfigId,String modelName,String status,Integer promptTokens,Integer completionTokens,Integer totalTokens,
      String errorMessage,Instant createdAt,Instant updatedAt) {
    this(id,conversationId,parentMessageId,role,content,reasoningContent,modelConfigId,modelName,status,promptTokens,
        completionTokens,totalTokens,errorMessage,createdAt,updatedAt,MessageType.TEXT,null,List.of(),null,List.of(),List.of(),null,null,null,null,null,null,null,null);
  }
}
