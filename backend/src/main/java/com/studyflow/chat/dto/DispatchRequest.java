package com.studyflow.chat.dto;

import jakarta.validation.constraints.*;
import java.util.*;

public record DispatchRequest(@Size(min=1,max=36) String conversationId,@NotBlank @Size(max=36) String modelConfigId,
    @NotBlank @Size(max=32000) String content,@Size(max=20) List<@NotBlank String> attachmentIds,
    boolean imageIntent,boolean confirmReferences,@Size(max=36) String maskId,Map<String,Object> parameters,boolean explicitMode) {
  public DispatchRequest(String conversationId,String modelConfigId,String content,List<String> attachmentIds,
      boolean imageIntent,boolean confirmReferences,String maskId,Map<String,Object> parameters) {
    this(conversationId,modelConfigId,content,attachmentIds,imageIntent,confirmReferences,maskId,parameters,false);
  }
  public DispatchRequest {
    attachmentIds=attachmentIds==null?List.of():attachmentIds;
    parameters=parameters==null?Map.of():parameters;
  }
}
