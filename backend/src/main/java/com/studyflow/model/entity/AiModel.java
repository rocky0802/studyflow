package com.studyflow.model.entity;

import java.time.Instant;

public record AiModel(String id, String providerId, String modelId, String displayName, String modelType,
    boolean enabled, Boolean supportsStreaming, Boolean supportsVision, Boolean supportsTools, Boolean supportsReasoning,
    Integer contextWindow, Integer maxOutputTokens, Double temperature, Double topP, int sortOrder, Instant createdAt, Instant updatedAt) {}
