package com.studyflow.chat.entity;
import java.time.Instant;
public record Conversation(String id,long userId,String title,String modelConfigId,String systemPrompt,boolean pinned,
    String headMessageId,String activeJobId,Instant createdAt,Instant updatedAt) {}
