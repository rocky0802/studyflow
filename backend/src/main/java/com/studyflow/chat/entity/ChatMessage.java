package com.studyflow.chat.entity;
import java.time.Instant;
public record ChatMessage(String id,String conversationId,String parentMessageId,String role,String content,String reasoningContent,
    String modelConfigId,String modelName,String status,Integer promptTokens,Integer completionTokens,Integer totalTokens,
    String errorMessage,Instant createdAt,Instant updatedAt) {}
