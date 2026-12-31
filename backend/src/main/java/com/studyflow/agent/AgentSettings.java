package com.studyflow.agent;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.studyflow.common.ApiException;
import com.studyflow.logging.*;
import com.studyflow.model.client.*;
import com.studyflow.model.client.AiModelClient.*;
import com.studyflow.model.entity.*;
import com.studyflow.model.service.ModelService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import static com.studyflow.model.enums.ModelCapabilityEnum.*;

@Service
public class AgentSettings {
  public record Route(boolean agent,boolean structured) {}
  public record Probe(String status,String traceId) {}
  private static final Pattern BUSINESS=Pattern.compile("(?i)邮件|邮箱|[\\w.+-]+@[\\w.-]+|笔记|知识库|工作台|待办|定时|提醒|录音|转写|周报|学习任务|日程|发信|收件箱|email|e-mail|send mail|my notes|长期记忆|QQ\\s*(Bot|机器人)");
  private static final Definition CHECK=new Definition("studyflow_probe","Call with value ping, then reply with just the returned code.",
      Map.of("type","object","properties",Map.of("value",Map.of("type","string","enum",List.of("ping"))),"required",List.of("value"),"additionalProperties",false));
  private final Semaphore slots=new Semaphore(3);
  private final ModelService models;
  private final JdbcTemplate db;
  private final ObjectReader reader;
  public AgentSettings(ModelService models,JdbcTemplate db,ObjectMapper json){
    this.models=models;this.db=db;
    reader=json.reader().with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
  }
  private String fingerprint(AiModel m,AiProvider p){
    // Only a digest is stored. Changing the upstream, credentials or routing invalidates a previous proof.
    var r=m.routing();
    String key=Arrays.asList(m.modelId(),m.providerId(),new TreeSet<>(r.supportedProtocols()),r.defaultProtocol(),
        new TreeSet<>(r.capabilities()),r.endpointOverride(),new TreeMap<>(r.defaultParameters()),r.requestTimeout(),
        r.maxReferences(),new TreeSet<>(r.reasoningEfforts()),r.defaultEffort(),r.reasoningSummary(),r.reasoningParameter(),
        m.supportsStreaming(),p.baseUrl(),p.endpointType(),p.endpointOverride(),p.encryptedKey(),
        p.defaultHeaders()==null?null:new TreeMap<>(p.defaultHeaders())).toString();
    try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
    catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
  }
  private String status(long user,AiModel m){
    String fingerprint=fingerprint(m,models.chatProvider(user,m));
    return db.queryForList("SELECT status FROM agent_probe WHERE user_id=? AND model_id=? AND fingerprint=?",String.class,user,m.id(),fingerprint).stream().findFirst().orElse("UNTESTED");
  }
  Map<String,String> statuses(long user){
    var result=new LinkedHashMap<String,String>();
    for(var view:models.availableModels(user))result.put(view.config().id(),status(user,view.config()));
    return result;
  }
  private boolean nativeTools(long user,AiModel m){
    if(!m.routing().capabilities().contains(TOOL_CALLING))return false;
    String state=status(user,m);
    return "SUPPORTED".equals(state)||"UNTESTED".equals(state);
  }
  public Route resolve(long user,AiModel current,String mode,String text,boolean stream){
    if(!"agent".equals(mode)&&!("auto".equals(mode)&&BUSINESS.matcher(text).find()))return new Route(false,false);
    if(!stream)throw ApiException.invalid("智能体需要使用流式对话接口");
    return new Route(true,!nativeTools(user,current));
  }
  Probe test(long user,String id){
    var m=models.available(user,id);var p=models.chatProvider(user,m);
    if(!slots.tryAcquire())throw new ApiException(429,"TEST_LIMIT","同时最多执行三个工具测试");
    long start=System.nanoTime();String status;
    try{status=probe(m,p.route(p.endpointType(),Math.min(p.timeoutMs(),p.requestSettings().testTimeoutMs()),p.endpointOverride()));}
    catch(UpstreamException ex){
      Events.warn("agent","probe_failed",ex,"model",id,"protocol",p.endpointType(),"ms",Events.ms(start));
      status=switch(ex.code()){
        case "TIMEOUT" -> "TIMEOUT";
        case "INVALID_TOOL_CALL","INVALID_RESPONSE","TRUNCATED_STREAM","INCOMPLETE_RESPONSE" -> "PROTOCOL_ERROR";
        default -> Objects.equals(ex.upstreamStatus(),400)||Objects.equals(ex.upstreamStatus(),422)?"PROTOCOL_ERROR":"UPSTREAM_ERROR";
      };
    }finally{slots.release();}
    db.update("INSERT INTO agent_probe(user_id,model_id,fingerprint,status) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE fingerprint=?,status=?,tested_at=CURRENT_TIMESTAMP(3)",user,id,fingerprint(m,p),status,fingerprint(m,p),status);
    Events.info("agent","probe_completed","model",id,"providerId",p.id(),"protocol",p.endpointType(),"status",status,"ms",Events.ms(start));
    return new Probe(status,Trace.capture().get("traceId"));
  }
  private String probe(AiModel m,AiProvider p){
    var turns=new ArrayList<Turn>();turns.add(new Turn("user","Call studyflow_probe once with value ping. Reply only with its returned code."));
    String code=UUID.randomUUID().toString();
    for(int round=0;round<2;round++){
      var input=new ChatInput(m.modelId(),List.copyOf(turns),null,null,512,List.of(),m.routing().effort(null),false,m.routing().reasoningParameter(),List.of(CHECK));
      var calls=new ArrayList<ToolCall>();var answer=new StringBuilder();
      models.stream(m,p,input,new CallControl(),c->{calls.addAll(c.calls());answer.append(c.content());});
      if(round==1)return calls.isEmpty()&&code.equals(answer.toString().strip())?"SUPPORTED":"PROTOCOL_ERROR";
      if(calls.isEmpty())return "UNSUPPORTED";
      if(calls.size()!=1||!CHECK.name().equals(calls.get(0).function().name()))return "PROTOCOL_ERROR";
      var call=calls.get(0);
      try{
        JsonNode args=reader.readTree(call.function().arguments());
        if(args==null||!args.isObject()||args.size()!=1||!"ping".equals(args.path("value").asText()))return "INVALID_ARGUMENTS";
      }catch(java.io.IOException e){return "INVALID_ARGUMENTS";}
      turns.add(new Turn("assistant",answer.toString(),calls,null));turns.add(new Turn("tool",code,null,call.id()));
    }
    throw new IllegalStateException();
  }
}
