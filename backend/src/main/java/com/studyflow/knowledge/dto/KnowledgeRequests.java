package com.studyflow.knowledge.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public final class KnowledgeRequests {
  private KnowledgeRequests() {}
  public record Settings(@Size(max=80) String name,@Size(max=500) String description,@Size(max=40) String category,
      @Pattern(regexp="book|database|file") String icon,@Size(max=12) List<@NotBlank @Size(max=32) String> tags,
      Boolean pinned,@Size(max=36) String embeddingModelId,@Size(max=36) String rerankModelId,@Size(max=36) String chatModelId,
      @Min(128) @Max(4000) Integer chunkSize,@Min(0) @Max(1000) Integer chunkOverlap,
      @Pattern(regexp="STRUCTURE|WINDOW|TOKEN") String splitStrategy,@Min(1) @Max(20) Integer topK,
      @DecimalMin("-1") @DecimalMax("1") Double similarityThreshold,@Pattern(regexp="VECTOR|HYBRID|KEYWORD") String strategy) {}
  public record Import(@NotBlank @Size(max=36) String attachmentId,@Size(max=240) String name,
      @Pattern(regexp="FILE|TEXT|NOTE|OCR|RECORDING|CHAT|ATTACHMENT") String sourceType,@Size(max=64) String sourceId,
      @Size(max=48000) String extractedText) {}
  public record Batch(@NotEmpty @Size(max=20) List<@NotBlank @Size(max=36) String> attachmentIds) {}
  public record Rename(@NotBlank @Size(max=240) String name) {}
  public record Query(@NotBlank @Size(max=8000) String question,@Min(1) @Max(20) Integer topK,
      @DecimalMin("-1") @DecimalMax("1") Double threshold,@Pattern(regexp="VECTOR|HYBRID|KEYWORD") String strategy,
      @Size(max=50) List<@NotBlank @Size(max=36) String> documentIds,@Positive Integer pageNumber,@Size(max=200) String section) {
    public Query(String question,Integer topK,Double threshold,String strategy,List<String> documentIds) {
      this(question,topK,threshold,strategy,documentIds,null,null);
    }
  }
  public record Multi(@NotEmpty @Size(max=5) List<@NotBlank @Size(max=36) String> baseIds,@NotNull @jakarta.validation.Valid Query query) {}
  public record Selection(@NotNull @Size(max=5) List<@NotBlank @Size(max=36) String> baseIds,
      @Size(max=50) List<@NotBlank @Size(max=36) String> documentIds,boolean allowGeneral) {}
}
