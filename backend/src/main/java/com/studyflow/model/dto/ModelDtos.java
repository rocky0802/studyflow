package com.studyflow.model.dto;

import com.studyflow.model.entity.AiModel;
import com.studyflow.model.entity.ModelRouting;
import com.studyflow.model.entity.AiProvider;
import java.util.Map;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class ModelDtos {
  private ModelDtos() {}
  public record ProviderRequest(@NotBlank @Size(max=100) String name, @Size(max=40) String providerType,
      @NotBlank @Size(max=500) String baseUrl, @Size(max=4096) String apiKey, @Size(max=40) String endpointType,
      Boolean enabled, @Min(1000) @Max(180000) Integer timeoutMs, Map<String,String> defaultHeaders,
      AiProvider.RequestSettings requestSettings) {
    public ProviderRequest(String name,String type,String url,String key,String protocol,Boolean enabled,Integer timeout) {
      this(name,type,url,key,protocol,enabled,timeout,null,null);
    }
  }
  public record ProviderView(String id, String name, String providerType, String baseUrl, String endpointType,
      boolean enabled, int timeoutMs, boolean apiKeyConfigured, String maskedApiKey, Instant createdAt, Instant updatedAt,
      Map<String,String> defaultHeaders,AiProvider.RequestSettings requestSettings) {}
  public record ModelRequest(@NotBlank String providerId, @NotBlank @Size(max=200) String modelId,
      @NotBlank @Size(max=200) String displayName, @NotBlank String modelType, Boolean enabled,
      Boolean supportsStreaming, Boolean supportsVision, Boolean supportsTools, Boolean supportsReasoning,
      @Min(256) @Max(2000000) Integer contextWindow, @Min(1) @Max(32768) Integer maxOutputTokens,
      @DecimalMin("0") @DecimalMax("2") Double temperature, @DecimalMin("0") @DecimalMax("1") Double topP,
      @Min(0) @Max(100000) Integer sortOrder, ModelRouting routing, Boolean defaultImage) {
    public ModelRequest(String provider,String model,String name,String type,Boolean enabled,Boolean stream,Boolean vision,
        Boolean tools,Boolean reasoning,Integer window,Integer max,Double temp,Double topP,Integer order,ModelRouting routing) {
      this(provider,model,name,type,enabled,stream,vision,tools,reasoning,window,max,temp,topP,order,routing,null);
    }
    public ModelRequest(String provider,String model,String name,String type,Boolean enabled,Boolean stream,Boolean vision,
        Boolean tools,Boolean reasoning,Integer window,Integer max,Double temp,Double topP,Integer order) {
      this(provider,model,name,type,enabled,stream,vision,tools,reasoning,window,max,temp,topP,order,null);
    }
  }
  public record ModelView(AiModel config, boolean isDefault, boolean defaultImage) {}
  public record StatusRequest(@NotNull Boolean enabled) {}
  public record DefaultRequest(@NotBlank String modelConfigId) {}
  public record IdsRequest(@NotEmpty @Size(max=20) List<@NotBlank String> ids) {}
  public record ImportRequest(@NotBlank String providerId, @NotEmpty @Size(max=200) List<@NotBlank @Size(max=200) String> modelIds) {}
  public record RemoteModel(String id, String ownedBy, String modelType, ModelRouting routing, String source) {}
  public record TestResult(boolean success, Integer httpStatus, long latencyMs, String modelName,
      String errorType, String message, Instant testedAt, String testType) {}
}
