package com.studyflow.model.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;

public record AiProvider(String id, long userId, String name, String providerType, String baseUrl,
    @JsonIgnore String encryptedKey, String endpointType, boolean enabled, int timeoutMs, Instant createdAt, Instant updatedAt) {}
