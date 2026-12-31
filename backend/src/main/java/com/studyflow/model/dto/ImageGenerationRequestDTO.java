package com.studyflow.model.dto;

import jakarta.validation.constraints.*;
import java.util.Map;

public record ImageGenerationRequestDTO(@Size(max=36) String modelConfigId,
    @Size(max=36) String conversationId, @NotBlank @Size(max=8000) String prompt,
    Map<String,Object> parameters, boolean testRequest, boolean confirmed, boolean explicitParameters) {
  public ImageGenerationRequestDTO(String modelConfigId,String conversationId,String prompt,Map<String,Object> parameters,
      boolean testRequest,boolean confirmed) {
    this(modelConfigId,conversationId,prompt,parameters,testRequest,confirmed,false);
  }
}
