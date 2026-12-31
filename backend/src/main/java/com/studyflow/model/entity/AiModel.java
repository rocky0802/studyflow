package com.studyflow.model.entity;

import java.time.Instant;

public record AiModel(String id, String providerId, String modelId, String displayName, String modelType,
    boolean enabled, Boolean supportsStreaming, Boolean supportsVision, Boolean supportsTools, Boolean supportsReasoning,
    Integer contextWindow, Integer maxOutputTokens, Double temperature, Double topP, int sortOrder, Instant createdAt, Instant updatedAt,
    ModelRouting routing, String testStatus, Instant lastTestAt, String lastTestError,
    @com.fasterxml.jackson.annotation.JsonIgnore ReasoningReport probe) {
  public ModelRouting chatRouting(){
    var base=com.studyflow.model.router.ModelCatalog.chatDefaults(modelId,routing);
    if(probe==null || base==null || base.reasoningParameter()!=null && !base.reasoningParameter().equals(probe.mapping()))return base;
    return probe.apply(base);
  }
  @com.fasterxml.jackson.annotation.JsonProperty public java.util.Set<String> availableEfforts(){return routing==null?java.util.Set.of():chatRouting().reasoningEfforts();}
  @com.fasterxml.jackson.annotation.JsonProperty public boolean effortsRejected(){
    return probe!=null && availableEfforts().isEmpty() && probe.decisions().size()==("DEEPSEEK_THINKING".equals(probe.mapping())?4:5)
        && !probe.decisions().containsValue(true);
  }
  @com.fasterxml.jackson.annotation.JsonProperty public String probeStatus(){return probe==null?null:probe.status();}
  @com.fasterxml.jackson.annotation.JsonProperty public Long probeStartedAt(){return probe==null?null:probe.startedAt();}
  public AiModel(String id,String providerId,String modelId,String displayName,String type,boolean enabled,
      Boolean stream,Boolean vision,Boolean tools,Boolean reasoning,Integer window,Integer max,Double temp,Double topP,
      int order,Instant created,Instant updated) {
    this(id,providerId,modelId,displayName,type,enabled,stream,vision,tools,reasoning,window,max,temp,topP,order,created,updated,null,null,null,null,null);
  }
}
