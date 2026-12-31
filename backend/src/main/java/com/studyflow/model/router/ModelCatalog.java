package com.studyflow.model.router;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.model.dto.ModelDtos.RemoteModel;
import com.studyflow.model.entity.ModelRouting;
import com.studyflow.model.enums.*;
import java.util.*;
import static com.studyflow.model.enums.ModelCapabilityEnum.*;
import static com.studyflow.model.enums.ModelProtocolEnum.*;

public final class ModelCatalog {
  private ModelCatalog() {}
  private static final java.util.regex.Pattern DEEPSEEK_V4=java.util.regex.Pattern.compile(
      "(?:.*/)?deepseek-v4(?:\\.1)?-(?:flash|pro)",java.util.regex.Pattern.CASE_INSENSITIVE);
  private static final java.util.regex.Pattern GPT_SOL=java.util.regex.Pattern.compile(
      "(?:.*/)?gpt-?6\\.2-?sol",java.util.regex.Pattern.CASE_INSENSITIVE);
  public static boolean gptSol(String id) { return GPT_SOL.matcher(id.trim()).matches(); }
  public static boolean deepSeekV4(String id) { return DEEPSEEK_V4.matcher(id.trim()).matches(); }
  public static boolean deepSeekOcr(String id) {
    return id!=null && (id.trim().equalsIgnoreCase("deepseek-ai/DeepSeek-OCR") || id.trim().equalsIgnoreCase("DeepSeek-OCR"));
  }

  // Older imports may contain only the model id and protocol. Do not overwrite manual settings.
  public static ModelRouting chatDefaults(String id,ModelRouting r) {
    if(r==null || !r.supports(r.chatProtocol()) || r.reasoningParameter()!=null || !r.reasoningEfforts().isEmpty())return r;
    boolean deep=deepSeekV4(id);
    if(!deep && !gptSol(id))return r;
    boolean responses=r.chatProtocol()==OPENAI_RESPONSES;
    var levels=deep?Set.of("none","low","high","xhigh"):Set.of("none","low","medium","high","xhigh");
    var capabilities=new HashSet<>(r.capabilities());capabilities.add(REASONING);
    return new ModelRouting(r.supportedProtocols(),r.defaultProtocol(),capabilities,r.endpointOverride(),r.defaultParameters(),
        r.requestTimeout(),r.maxReferences(),levels,null,r.reasoningSummary(),
        responses?"RESPONSES_REASONING_EFFORT":deep?"DEEPSEEK_THINKING":"CHAT_REASONING_EFFORT");
  }

  private static final Map<String,ModelTypeEnum> KNOWN=Map.of("dall-e-2",ModelTypeEnum.IMAGE,"dall-e-3",ModelTypeEnum.IMAGE,
      "whisper-1",ModelTypeEnum.ASR,"deepseek-chat",ModelTypeEnum.CHAT,"deepseek-reasoner",ModelTypeEnum.CHAT);
  public static ModelTypeEnum infer(String id) {
    String name=id.toLowerCase(Locale.ROOT).replaceFirst("^.*/","");
    if(deepSeekOcr(id)) return ModelTypeEnum.OCR;
    if(KNOWN.containsKey(name)) return KNOWN.get(name);
    if(gptSol(name)) return ModelTypeEnum.CHAT;
    if(name.matches("(gpt-image|dall-e|flux|stable-diffusion|imagen)([-.].*)?")) return ModelTypeEnum.IMAGE;
    if(name.contains("embedding") || name.startsWith("bge-m")) return ModelTypeEnum.EMBEDDING;
    if(name.contains("rerank")) return ModelTypeEnum.RERANK;
    if(name.matches("(tts-|.*-tts).*")) return ModelTypeEnum.TTS;
    if(name.contains("transcribe") || name.startsWith("whisper-")) return ModelTypeEnum.ASR;
    if(name.matches("(deepseek-(v|r)[0-9]|gpt-[345]|qwen[23]|glm-[45]|o[134]($|-)).*") && !name.matches(".*(image|audio|video|vision|realtime).*")) return ModelTypeEnum.CHAT;
    return ModelTypeEnum.UNKNOWN;
  }
  public static ModelRouting defaults(ModelTypeEnum type,String providerDefault) {
    return switch(type) {
      case CHAT -> {
        var protocol=parse(providerDefault==null?"openai-chat-completions":providerDefault);
        yield route(protocol.image()?OPENAI_CHAT_COMPLETIONS:protocol,TEXT_INPUT,TEXT_OUTPUT);
      }
      case IMAGE -> route(OPENAI_IMAGE_GENERATIONS,TEXT_INPUT,IMAGE_OUTPUT,IMAGE_GENERATION);
      case VISION -> route(OPENAI_CHAT_COMPLETIONS,TEXT_INPUT,TEXT_OUTPUT,IMAGE_INPUT,VISION);
      case OCR -> route(OPENAI_CHAT_COMPLETIONS,TEXT_INPUT,TEXT_OUTPUT,IMAGE_INPUT,OCR);
      case EMBEDDING -> route(OPENAI_EMBEDDINGS,TEXT_INPUT,EMBEDDING);
      case RERANK -> route(ModelProtocolEnum.RERANK,ModelCapabilityEnum.RERANK);
      case ASR -> route(OPENAI_AUDIO_TRANSCRIPTIONS,AUDIO_INPUT,SPEECH_TO_TEXT,TEXT_OUTPUT);
      case TTS -> route(OPENAI_AUDIO_SPEECH,TEXT_INPUT,TEXT_TO_SPEECH,AUDIO_OUTPUT);
      case VIDEO -> route(ModelProtocolEnum.VIDEO_GENERATION,ModelCapabilityEnum.VIDEO_GENERATION);
      default -> new ModelRouting(Set.of(),null,Set.of(),null,Map.of(),null,null);
    };
  }
  private static ModelRouting route(ModelProtocolEnum p,ModelCapabilityEnum... caps) {
    return new ModelRouting(Set.of(p),p,Set.of(caps),null,Map.of(),null,null);
  }
  public static ModelRouting legacy(ModelTypeEnum type,String protocol,Boolean stream,Boolean vision,Boolean tools,Boolean reasoning) {
    var r=defaults(type,protocol);
    var caps=new HashSet<>(r.capabilities());
    if(Boolean.TRUE.equals(stream)) caps.add(STREAMING);
    if(Boolean.TRUE.equals(vision)) caps.add(IMAGE_INPUT);
    if(Boolean.TRUE.equals(tools)) caps.add(TOOL_CALLING);
    if(Boolean.TRUE.equals(reasoning)) caps.add(REASONING);
    return new ModelRouting(r.supportedProtocols(),r.defaultProtocol(),caps,null,Map.of(),null,null);
  }
  public static RemoteModel discover(JsonNode item,String providerDefault) {
    String id=item.path("id").asText(),owner=item.path("owned_by").asText("");
    ModelTypeEnum type=infer(id);
    String source=KNOWN.containsKey(id.toLowerCase(Locale.ROOT))?"REGISTRY":type==ModelTypeEnum.UNKNOWN?"UNKNOWN":"NAME";
    try { type=ModelTypeEnum.valueOf(item.path("model_type").asText().toUpperCase(Locale.ROOT)); source="METADATA"; }
    catch(IllegalArgumentException ignored) { /* OpenAI /models need not declare a type. */ }
    var caps=EnumSet.noneOf(ModelCapabilityEnum.class);
    for(var c:item.path("capabilities")) try { caps.add(ModelCapabilityEnum.valueOf(c.asText().toUpperCase(Locale.ROOT))); } catch(IllegalArgumentException ignored) {}
    if(caps.contains(IMAGE_GENERATION) || caps.contains(IMAGE_EDIT)) type=ModelTypeEnum.IMAGE;
    else if(caps.contains(EMBEDDING)) type=ModelTypeEnum.EMBEDDING;
    else if(caps.contains(SPEECH_TO_TEXT)) type=ModelTypeEnum.ASR;
    else if(caps.contains(TEXT_TO_SPEECH)) type=ModelTypeEnum.TTS;
    else if(caps.contains(ModelCapabilityEnum.RERANK)) type=ModelTypeEnum.RERANK;
    else if(caps.contains(TEXT_OUTPUT) && caps.contains(TEXT_INPUT)) type=ModelTypeEnum.CHAT;
    var protocols=new LinkedHashSet<ModelProtocolEnum>();
    for(var p:item.path("supported_protocols")) try { protocols.add(parse(p.asText())); } catch(IllegalArgumentException ignored) {}
    if(item.path("supported_protocols").isArray() && !item.path("supported_protocols").isEmpty() && protocols.isEmpty()) {
      return new RemoteModel(id,owner,"UNKNOWN",defaults(ModelTypeEnum.UNKNOWN,null),"UNKNOWN");
    }
    if(!protocols.isEmpty()) {
      if(protocols.stream().anyMatch(ModelProtocolEnum::image)) type=ModelTypeEnum.IMAGE;
      else if(protocols.stream().anyMatch(ModelProtocolEnum::chat)) type=ModelTypeEnum.CHAT;
      else if(protocols.contains(OPENAI_EMBEDDINGS)) type=ModelTypeEnum.EMBEDDING;
      else if(protocols.contains(OPENAI_AUDIO_TRANSCRIPTIONS)) type=ModelTypeEnum.ASR;
      else if(protocols.contains(OPENAI_AUDIO_SPEECH)) type=ModelTypeEnum.TTS;
      if(protocols.contains(OPENAI_IMAGE_EDITS)) caps.add(IMAGE_EDIT);
      if(protocols.contains(OPENAI_IMAGE_GENERATIONS)) caps.add(IMAGE_GENERATION);
      if(protocols.stream().anyMatch(ModelProtocolEnum::chat)) caps.addAll(Set.of(TEXT_INPUT,TEXT_OUTPUT));
    }
    // A familiar model id must not override an explicit text-only declaration.
    if(caps.contains(OCR) || (deepSeekOcr(id) && (caps.contains(IMAGE_INPUT) || caps.contains(VISION)))) type=ModelTypeEnum.OCR;
    else if(deepSeekOcr(id) && type==ModelTypeEnum.OCR && !"METADATA".equals(source))
      type=protocols.stream().anyMatch(ModelProtocolEnum::chat)?ModelTypeEnum.CHAT:ModelTypeEnum.UNKNOWN;
    var r=defaults(type,providerDefault);
    if(!caps.isEmpty() || !protocols.isEmpty()) {
      source="METADATA";
      if(caps.contains(IMAGE_EDIT)) {
        caps.addAll(Set.of(TEXT_INPUT,IMAGE_INPUT,IMAGE_OUTPUT));
        if(protocols.isEmpty()) {
          if(caps.contains(IMAGE_GENERATION)) protocols.add(OPENAI_IMAGE_GENERATIONS);
          protocols.add(OPENAI_IMAGE_EDITS);
        }
      } else caps.addAll(r.capabilities());
      if(protocols.isEmpty()) protocols.addAll(r.supportedProtocols());
      r=new ModelRouting(protocols,protocols.stream().findFirst().orElse(null),caps,null,Map.of(),null,null);
    }
    return new RemoteModel(id,owner,type.name(),r,source);
  }
}
