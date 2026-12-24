package com.studyflow.model.dto;

import com.studyflow.model.entity.AiModel;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ModelDtos {
  private ModelDtos() {}
  public record ProviderRequest(@NotBlank @Size(max=100) String name, @Size(max=40) String providerType,
      @NotBlank @Size(max=500) String baseUrl, @Size(max=4096) String apiKey, @Size(max=40) String endpointType,
      Boolean enabled, @Min(1000) @Max(180000) Integer timeoutMs) {}
  public record ProviderView(String id, String name, String providerType, String baseUrl, String endpointType,
      boolean enabled, int timeoutMs, boolean apiKeyConfigured, String maskedApiKey, Instant createdAt, Instant updatedAt) {}
  public record ModelRequest(@NotBlank String providerId, @NotBlank @Size(max=200) String modelId,
      @NotBlank @Size(max=200) String displayName, @NotBlank String modelType, Boolean enabled,
      Boolean supportsStreaming, Boolean supportsVision, Boolean supportsTools, Boolean supportsReasoning,
      @Min(256) @Max(2000000) Integer contextWindow, @Min(1) @Max(32768) Integer maxOutputTokens,
      @DecimalMin("0") @DecimalMax("2") Double temperature, @DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(0) @Max(100000) Integer sortOrder) {}
  public record ModelView(AiModel config, boolean isDefault) {}
  public record StatusRequest(@NotNull Boolean enabled) {}
  public record DefaultRequest(@NotBlank String modelConfigId) {}
  public record IdsRequest(@NotEmpty @Size(max=20) List<@NotBlank String> ids) {}
  public record ImportRequest(@NotBlank String providerId, @NotEmpty @Size(max=200) List<@NotBlank @Size(max=200) String> modelIds) {}
  public record RemoteModel(String id, String ownedBy) {}
  public record TestResult(boolean success, Integer httpStatus, long latencyMs, String modelName,
      String errorType, String message, Instant testedAt, String testType) {}
}
