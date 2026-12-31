package com.studyflow.model.entity;

import com.studyflow.model.client.AiModelClient.Usage;
import com.studyflow.model.enums.ModelCapabilityEnum;
import java.util.*;

public record ReasoningReport(String model,String protocol,String mapping,long startedAt,long elapsedMs,
    String status,String current,int retries,List<Step> steps,String error,Map<String,Boolean> decisions) {
  public record Step(String effort,boolean stream,Map<String,Object> parameters,Integer httpStatus,
      Long firstTextMs,long elapsedMs,Usage usage,boolean summaryObserved,int retries,String result,String error) {
    public boolean accepted(){return "ACCEPTED".equals(result)||"EVIDENCE".equals(result);}
  }

  // Probe evidence is tied to this configuration revision, never written into manual settings.
  public ModelRouting apply(ModelRouting route) {
    if(route.chatProtocol()==null || !route.chatProtocol().key().equals(protocol))return route;
    var levels=new HashSet<>(route.reasoningEfforts());
    decisions.forEach((effort,accepted)->{if(accepted)levels.add(effort);else levels.remove(effort);});
    var caps=new HashSet<>(route.capabilities());
    if(!levels.isEmpty())caps.add(ModelCapabilityEnum.REASONING);
    return new ModelRouting(route.supportedProtocols(),route.defaultProtocol(),caps,route.endpointOverride(),
        route.defaultParameters(),route.requestTimeout(),route.maxReferences(),levels,
        levels.contains(route.defaultEffort())?route.defaultEffort():null,route.reasoningSummary(),
        levels.isEmpty()?route.reasoningParameter():mapping);
  }
}
