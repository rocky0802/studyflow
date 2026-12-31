package com.studyflow.model.router;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import org.slf4j.event.Level;
import com.studyflow.model.client.*;
import com.studyflow.model.adapter.ImageAdapter;
import com.studyflow.model.entity.*;
import com.studyflow.model.enums.*;
import com.studyflow.model.resolver.EndpointResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class ModelRequestRouter {
  private final List<AiModelClient> chatClients;
  private final int imageTimeout;
  private final List<ImageAdapter> imageClients;
  public ModelRequestRouter(List<AiModelClient> chatClients,List<ImageAdapter> imageClients,@Value("${studyflow.ai.image-timeout-ms:300000}") int timeout) {
    this.imageClients=imageClients;
    this.chatClients=chatClients; imageTimeout=Math.max(1000,Math.min(900000,timeout));
  }
  public ImageAdapter imageClient(ModelProtocolEnum protocol) {
    return imageClients.stream().filter(c->c.supports(protocol)).findFirst().orElseThrow(ModelRequestRouter::unsupported);
  }
  public AiModelClient chatClient(String key) {
    return chatClients.stream().filter(c->c.supports(key)).findFirst().orElseThrow(ModelRequestRouter::unsupported);
  }
  public static ApiException unsupported() { return new ApiException(422,"PROTOCOL_NOT_SUPPORTED","该协议尚未接入，不能执行推理"); }
  public static void validate(ModelRouting r) {
    if(!Set.of("none","low","medium","high","xhigh").containsAll(r.reasoningEfforts()) ||
        ((!r.reasoningEfforts().isEmpty()||r.reasoningSummary()||r.reasoningParameter()!=null) && (r.chatProtocol()==null||!r.capabilities().contains(ModelCapabilityEnum.REASONING))) ||
        (!r.reasoningEfforts().isEmpty() && r.reasoningParameter()==null) ||
        (r.reasoningParameter()!=null && ("RESPONSES_REASONING_EFFORT".equals(r.reasoningParameter())
            ? r.chatProtocol()!=ModelProtocolEnum.OPENAI_RESPONSES : r.chatProtocol()!=ModelProtocolEnum.OPENAI_CHAT_COMPLETIONS)) ||
        (r.reasoningSummary() && r.chatProtocol()!=ModelProtocolEnum.OPENAI_RESPONSES))
      throw ApiException.invalid("请按聊天协议和推理能力配置思考强度及摘要");
    r.effort(null);
    if(r.defaultProtocol()==null && !r.supportedProtocols().isEmpty() || r.defaultProtocol()!=null && !r.supportedProtocols().contains(r.defaultProtocol()))
      throw ApiException.invalid("默认协议必须属于所选协议");
    for(var protocol:r.supportedProtocols()) if((protocol.chat() || protocol.image() || protocol==ModelProtocolEnum.OPENAI_AUDIO_TRANSCRIPTIONS || protocol==ModelProtocolEnum.OPENAI_EMBEDDINGS || protocol==ModelProtocolEnum.RERANK) && !r.supports(protocol))
      throw new ApiException(422,"CAPABILITY_MISMATCH","所选协议缺少对应的输入、输出或操作能力");
    if(r.requestTimeout()!=null && (r.requestTimeout()<1000 || r.requestTimeout()>(r.chatProtocol()!=null?180000:900000)))
      throw ApiException.invalid("模型超时需为 1 至 180 秒，纯图片模型最长 900 秒");
    if(r.maxReferences()!=null && (r.maxReferences()<1 || r.maxReferences()>4)) throw ApiException.invalid("参考图数量应为 1 至 4");
    if(r.endpointOverride()!=null) EndpointResolver.resource(r.endpointOverride());
    if(!r.defaultParameters().isEmpty() && r.supportedProtocols().stream().noneMatch(ModelProtocolEnum::image))
      throw ApiException.invalid("非图片模型不能设置生图参数");
    validateParameters(r.defaultParameters());
  }
  public static void validateParameters(Map<String,Object> parameters) {
    for(var entry:parameters.entrySet()) {
      Object raw=entry.getValue(); String s=raw instanceof String text?text:"";
      boolean valid=switch(entry.getKey()) {
        case "n" -> raw instanceof Integer n && n>=1 && n<=4;
        case "size" -> s.equals("auto") || s.matches("[1-9][0-9]{1,3}x[1-9][0-9]{1,3}") &&
            Arrays.stream(s.split("x")).mapToInt(Integer::parseInt).allMatch(x->x<=4096);
        case "quality" -> Set.of("auto","standard","hd","low","medium","high","xhigh","max").contains(s);
        case "background" -> Set.of("auto","transparent","opaque").contains(s);
        case "output_format" -> Set.of("png","webp","jpeg").contains(s);
        case "response_format" -> Set.of("url","b64_json").contains(s);
        case "style" -> Set.of("natural","vivid").contains(s);
        default -> false;
      };
      if(!valid) throw ApiException.invalid("未知或无效的图片参数，请检查尺寸、格式和数量（1 至 4 张）");
    }
  }
  public AiProvider route(AiProvider provider,AiModel model,ModelProtocolEnum protocol) {
    if(!provider.id().equals(model.providerId())) throw ApiException.missing();
    if(!provider.enabled() || !model.enabled()) throw new ApiException(409,"MODEL_DISABLED","模型或供应商已停用");
    var r=model.routing();
    if(protocol==null || !r.supportedProtocols().contains(protocol)) throw new ApiException(422,"PROTOCOL_MISMATCH","模型未配置本次操作的协议");
    if(!protocol.chat() && !protocol.image() && protocol!=ModelProtocolEnum.OPENAI_AUDIO_TRANSCRIPTIONS && protocol!=ModelProtocolEnum.OPENAI_EMBEDDINGS && protocol!=ModelProtocolEnum.RERANK) throw unsupported();
    if(!r.supports(protocol)) throw new ApiException(422,"CAPABILITY_MISMATCH","模型不支持本次操作");
    int timeout=r.requestTimeout()!=null?r.requestTimeout():protocol.image()?provider.requestSettings().imageTotalTimeoutMs():provider.requestSettings().textTotalTimeoutMs();
    Events.write(ModelRequestRouter.class,Level.DEBUG,"model","route_selected",null,
        "model",model.modelId(),"providerId",provider.id(),"protocol",protocol);
    return provider.route(protocol.key(),timeout,protocol==r.defaultProtocol()?r.endpointOverride():null);
  }
}
