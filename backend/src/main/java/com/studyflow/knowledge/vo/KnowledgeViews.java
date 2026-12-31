package com.studyflow.knowledge.vo;

import com.studyflow.knowledge.entity.*;
import java.time.Instant;
import java.util.*;

public final class KnowledgeViews {
  private KnowledgeViews() {}
  public record Page<T>(List<T> items,long total,int page,int pageSize) {}
  public record Stats(long totalKnowledgeBases,long totalDocuments,long parsedDocuments,long readyDocuments,long totalStorageBytes) {}
  public record Base(String id,String name,String description,String category,String icon,List<String> tags,boolean pinned,
      String embeddingModelId,String rerankModelId,String chatModelId,int chunkSize,int chunkOverlap,String splitStrategy,
      int topK,Double similarityThreshold,String strategy,Instant createdAt,Instant updatedAt,long documentCount,long readyDocumentCount,long totalSize) {
    public static Base of(KnowledgeBase b,Stats s) {
      return new Base(b.id,b.name,b.description,b.category,b.icon,b.tags.isBlank()?List.of():List.of(b.tags.split("\n")),b.pinned,
          b.embeddingModelId,b.rerankModelId,b.chatModelId,b.chunkSize,b.chunkOverlap,b.splitStrategy,b.topK,b.similarityThreshold,b.strategy,
          b.createdAt,b.updatedAt,s.totalDocuments,s.readyDocuments,s.totalStorageBytes);
    }
  }
  public record Document(String id,String knowledgeBaseId,String attachmentId,String name,String sourceType,String sourceId,String fileType,
      String mimeType,long size,boolean parsed,String status,int progress,int chunkCount,String indexVersion,Integer dimension,
      String errorMessage,String notice,Instant createdAt,Instant updatedAt) {
    public static Document of(KnowledgeDocument d) {
      return new Document(d.id,d.knowledgeBaseId,d.attachmentId,d.name,d.sourceType,d.sourceId,d.fileType,d.mimeType,d.fileSize,
          d.parsed,d.status,d.progress,d.chunkCount,d.indexVersion,d.dimension,d.errorMessage,d.notice,d.createdAt,d.updatedAt);
    }
  }
  public record Chunk(String id,int chunkIndex,Integer pageNumber,String section,String content,int tokenEstimate,Integer tokenCount,String contentHash) {
    public static Chunk of(KnowledgeChunk c) { return new Chunk(c.id,c.chunkIndex,c.pageNumber,c.section,c.content,c.tokenEstimate,c.tokenCount,c.contentHash); }
  }
  public record IndexCheck(String indexVersion,long expected,long stored,long vectors,boolean consistent) {}
  public record Citation(String id,String knowledgeBaseId,String documentId,String documentName,int chunkIndex,Integer pageNumber,
      String section,String content,Double score,Double rerankScore,int originalRank,Double rankScore) {}
  public record Result(List<Citation> citations,long latencyMs,Map<String,String> strategies) {
    public Result(List<Citation> citations,long latencyMs) { this(citations,latencyMs,Map.of()); }
  }
}
