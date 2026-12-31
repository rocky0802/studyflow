package com.studyflow.model.entity;

import com.studyflow.model.enums.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.*;
import static com.studyflow.model.enums.ModelCapabilityEnum.*;
import static com.studyflow.model.enums.ModelProtocolEnum.*;

public record ModelRouting(Set<ModelProtocolEnum> supportedProtocols, ModelProtocolEnum defaultProtocol,
    Set<ModelCapabilityEnum> capabilities, String endpointOverride, Map<String,Object> defaultParameters,
    Integer requestTimeout, Integer maxReferences,Set<String> reasoningEfforts,String defaultEffort,boolean reasoningSummary,
    String reasoningParameter) {
  public ModelRouting(Set<ModelProtocolEnum> protocols,ModelProtocolEnum protocol,Set<ModelCapabilityEnum> caps,
      String endpoint,Map<String,Object> params,Integer timeout,Integer references){
    this(protocols,protocol,caps,endpoint,params,timeout,references,Set.of(),null,false,null);
  }
  public ModelRouting(Set<ModelProtocolEnum> protocols,ModelProtocolEnum protocol,Set<ModelCapabilityEnum> caps,
      String endpoint,Map<String,Object> params,Integer timeout,Integer references,Set<String> efforts,String defaultEffort,boolean summary){
    this(protocols,protocol,caps,endpoint,params,timeout,references,efforts,defaultEffort,summary,null);
  }
  public ModelRouting {
    reasoningEfforts=reasoningEfforts==null?Set.of():Set.copyOf(reasoningEfforts);
    supportedProtocols = supportedProtocols == null ? Set.of() : Set.copyOf(supportedProtocols);
    capabilities = capabilities == null ? Set.of() : Set.copyOf(capabilities);
    defaultParameters = defaultParameters == null ? Map.of() : Map.copyOf(defaultParameters);
    if(reasoningParameter!=null && !Set.of("CHAT_REASONING_EFFORT","RESPONSES_REASONING_EFFORT","DEEPSEEK_THINKING").contains(reasoningParameter))
      throw com.studyflow.common.ApiException.invalid("不支持该推理参数映射");
  }
  public String effort(String requested){
    String value=requested==null||requested.equals("default")?defaultEffort:requested;
    if(value!=null && (!capabilities.contains(REASONING)||reasoningParameter==null||!reasoningEfforts.contains(value)))
      throw com.studyflow.common.ApiException.invalid("当前模型不支持所选思考强度");
    return value;
  }
  @JsonProperty(access=JsonProperty.Access.READ_ONLY) public List<String> inputModalities() {
    return modalities(TEXT_INPUT, IMAGE_INPUT, AUDIO_INPUT);
  }
  @JsonProperty(access=JsonProperty.Access.READ_ONLY) public List<String> outputModalities() {
    return modalities(TEXT_OUTPUT, IMAGE_OUTPUT, AUDIO_OUTPUT, ModelCapabilityEnum.VIDEO_GENERATION, EMBEDDING);
  }
  private List<String> modalities(ModelCapabilityEnum... values) {
    return Arrays.stream(values).filter(capabilities::contains).map(c->c.name().split("_")[0]).toList();
  }
  public boolean supports(ModelProtocolEnum protocol) {
    if (protocol==null || !supportedProtocols.contains(protocol)) return false;
    if (protocol.chat()) return capabilities.containsAll(Set.of(TEXT_INPUT,TEXT_OUTPUT));
    if (protocol==OPENAI_EMBEDDINGS) return capabilities.containsAll(Set.of(TEXT_INPUT,EMBEDDING));
    if (protocol==ModelProtocolEnum.RERANK) return capabilities.contains(ModelCapabilityEnum.RERANK);
    if (protocol==OPENAI_IMAGE_GENERATIONS) return capabilities.containsAll(Set.of(TEXT_INPUT,IMAGE_GENERATION,IMAGE_OUTPUT));
    if (protocol==OPENAI_IMAGE_EDITS) return capabilities.containsAll(Set.of(TEXT_INPUT,IMAGE_INPUT,IMAGE_EDIT,IMAGE_OUTPUT));
    if (protocol==OPENAI_AUDIO_TRANSCRIPTIONS) return capabilities.containsAll(Set.of(AUDIO_INPUT,SPEECH_TO_TEXT,TEXT_OUTPUT));
    return false;
  }
  public boolean vision() {
    return supports(chatProtocol()) && (capabilities.contains(VISION) || capabilities.contains(OCR)
        || capabilities.contains(IMAGE_INPUT) && !supports(OPENAI_IMAGE_EDITS));
  }
  public ModelProtocolEnum chatProtocol() {
    if(defaultProtocol!=null && defaultProtocol.chat()) return defaultProtocol;
    return supportedProtocols.stream().filter(ModelProtocolEnum::chat).sorted().findFirst().orElse(null);
  }
}
