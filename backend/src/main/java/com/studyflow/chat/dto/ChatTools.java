package com.studyflow.chat.dto;

import jakarta.validation.constraints.*;
import java.util.Map;

public final class ChatTools {
  private ChatTools(){}
  public record Settings(@Size(max=36) String optimizerModelId,@NotBlank String searchProvider,
      @NotBlank @Size(max=500) String baseUrl,@Size(max=512) String apiKey,boolean removeKey,
      boolean enabled,@Min(1) @Max(8) int resultCount,@Min(1000) @Max(20000) int timeoutMs,
      Style optimizerStyle,@Pattern(regexp="basic|advanced") String searchDepth,
      @Pattern(regexp="all|[a-z]{2}(?:-[A-Z]{2})?") String language,
      @Min(0) @Max(2) Integer safeSearch,@Pattern(regexp="all|day|week|month|year") String timeRange,
      Boolean degradeOnFailure) {
    public Settings(String optimizerModelId,String searchProvider,String baseUrl,String apiKey,boolean removeKey,
        boolean enabled,int resultCount,int timeoutMs) {
      this(optimizerModelId,searchProvider,baseUrl,apiKey,removeKey,enabled,resultCount,timeoutMs,null,null,null,null,null,null);
    }
  }
  public record View(String optimizerModelId,String searchProvider,String baseUrl,boolean hasKey,
      boolean enabled,int resultCount,int timeoutMs,Style optimizerStyle,String searchDepth,String language,
      int safeSearch,String timeRange,boolean degradeOnFailure,Map<String,String> providerDefaults) {}
  public record OptimizerSettings(@Size(max=36) String optimizerModelId,@NotNull Style optimizerStyle) {}
  public record ConnectionTest(boolean success,String provider,Integer httpStatus,long durationMs,int resultCount,
      String errorCode,String message) {}
  public enum Mode { TEXT, IMAGE, EDIT }
  public enum Style { SMART, CONCISE, DETAILED }
  public record PromptOptimizeRequest(@NotBlank @Size(max=32000) String prompt,@NotNull Mode mode,
      Style style,@Size(max=36) String modelId) {}
  public record PromptOptimizeResponse(String originalPrompt,String optimizedPrompt,String modelName,long durationMs) {}
  public record Optimize(@NotBlank @Size(max=32000) String content,@Size(max=36) String modelConfigId,
      @NotBlank @Pattern(regexp="text|image|edit") String scene) {}
  public record Source(String title,String url,String domain,String snippet,String publishedAt) {
    public Source(String title,String url,String domain){this(title,url,domain,null,null);}
  }
  public record Evidence(Source source,String excerpt) {}
}
