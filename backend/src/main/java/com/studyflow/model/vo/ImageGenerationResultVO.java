package com.studyflow.model.vo;

import java.time.Instant;
import java.util.*;

public record ImageGenerationResultVO(String id,String conversationId,String modelConfigId,String modelName,
    String protocol,String endpoint,String prompt,Map<String,Object> parameters,String status,
    String errorCode,String errorMessage,Long latencyMs,Instant createdAt,List<ImageFile> images,Map<String,Long> usage) {
  public record ImageFile(String id,String url,String mime,int width,int height,String revisedPrompt) {}
  public record Output(List<ImageFile> images,Map<String,Long> usage) {}
}
