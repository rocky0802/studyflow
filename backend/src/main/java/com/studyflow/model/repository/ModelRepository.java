package com.studyflow.model.repository;

import com.studyflow.model.dto.ModelPreferences;

import com.studyflow.common.ApiException;
import com.studyflow.model.entity.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.studyflow.model.enums.ModelTypeEnum;
import com.studyflow.model.router.ModelCatalog;
import java.sql.SQLException;

@Repository
public class ModelRepository {
  private final JdbcTemplate jdbc;
  public ModelRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
  private static final ObjectMapper JSON=new ObjectMapper();
  private static String encode(Object value) {
    try { return JSON.writeValueAsString(value); } catch(Exception e) { throw ApiException.invalid("模型配置无法序列化",e); }
  }
  private static <T> T decode(String value,TypeReference<T> type) throws SQLException {
    try { return JSON.readValue(value,type); } catch(Exception e) { throw new SQLException("Invalid model configuration",e); }
  }
  private static final RowMapper<AiProvider> PROVIDER = (r,n) -> new AiProvider(r.getString("id"), r.getLong("user_id"), r.getString("name"), r.getString("provider_type"), r.getString("base_url"), r.getString("encrypted_key"), r.getString("endpoint_type"), r.getBoolean("enabled"), r.getInt("timeout_ms"), r.getTimestamp("created_at").toInstant(), r.getTimestamp("updated_at").toInstant(),r.getString("default_headers")==null?Map.of():decode(r.getString("default_headers"),new TypeReference<>(){}),null,r.getString("request_settings")==null?AiProvider.RequestSettings.defaults():decode(r.getString("request_settings"),new TypeReference<>(){}));
  private static final RowMapper<AiModel> MODEL = (r,n) -> {
    var type=ModelTypeEnum.valueOf(r.getString("model_type"));
    String raw=r.getString("routing"), remote=r.getString("model_id");
    Boolean stream=r.getObject("supports_streaming",Boolean.class), vision=r.getObject("supports_vision",Boolean.class),
        tools=r.getObject("supports_tools",Boolean.class), reasoning=r.getObject("supports_reasoning",Boolean.class);
    if(raw==null && type==ModelTypeEnum.CHAT && ModelCatalog.infer(remote)==ModelTypeEnum.IMAGE) {
      type=ModelTypeEnum.IMAGE; stream=vision=tools=reasoning=null;
    }
    ModelRouting route=raw==null?ModelCatalog.legacy(type,r.getString("default_protocol"),stream,vision,tools,reasoning):decode(raw,new TypeReference<>(){});
    String probe=r.getString("reasoning_probe");
    if(route.capabilities().contains(com.studyflow.model.enums.ModelCapabilityEnum.REASONING)) reasoning=true;
    String status=r.getString("test_status");
    if(status==null) status=route.defaultProtocol()==null?"UNCONFIGURED":route.supports(route.defaultProtocol())?"UNTESTED":"UNSUPPORTED";
    var tested=r.getTimestamp("last_test_at");
    return new AiModel(r.getString("id"),r.getString("provider_id"),remote,r.getString("display_name"),type.name(),r.getBoolean("enabled"),stream,vision,tools,reasoning,
        r.getObject("context_window",Integer.class),r.getObject("max_output_tokens",Integer.class),r.getObject("temperature",Double.class),r.getObject("top_p",Double.class),
        r.getInt("sort_order"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant(),route,status,tested==null?null:tested.toInstant(),r.getString("last_test_error"),
        probe==null?null:decode(probe,new TypeReference<ReasoningReport>(){}));
  };
  public List<AiProvider> providers(long user) { return jdbc.query("SELECT * FROM ai_providers WHERE user_id=? ORDER BY created_at,id", PROVIDER, user); }
  public AiProvider provider(long user, String id) { return jdbc.query("SELECT * FROM ai_providers WHERE user_id=? AND id=?", PROVIDER, user, id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void save(AiProvider p, boolean create) {
    if (create) jdbc.update("INSERT INTO ai_providers(id,user_id,name,provider_type,base_url,encrypted_key,endpoint_type,enabled,timeout_ms,request_settings) VALUES (?,?,?,?,?,?,?,?,?,?)", p.id(),p.userId(),p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),p.enabled(),p.timeoutMs(),encode(p.requestSettings()));
    else jdbc.update("UPDATE ai_providers SET name=?,provider_type=?,base_url=?,encrypted_key=?,endpoint_type=?,enabled=?,timeout_ms=?,request_settings=?,updated_at=CURRENT_TIMESTAMP WHERE id=? AND user_id=?", p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),p.enabled(),p.timeoutMs(),encode(p.requestSettings()),p.id(),p.userId());
    jdbc.update("UPDATE ai_providers SET default_headers=? WHERE id=? AND user_id=?",encode(p.defaultHeaders()),p.id(),p.userId());
  }
  public void deleteProvider(long user, String id) { provider(user,id); jdbc.update("DELETE FROM ai_providers WHERE user_id=? AND id=?", user,id); }
  public List<AiModel> models(long user) { return jdbc.query("SELECT m.* FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? ORDER BY m.sort_order,m.created_at,m.id", MODEL,user); }
  public AiModel model(long user, String id) { return jdbc.query("SELECT m.* FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? AND m.id=?",MODEL,user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public record ProbeSnapshot(long revision, ReasoningReport report) {}
  public ProbeSnapshot probe(long user, String id) {
    return jdbc.query("SELECT m.probe_revision,m.reasoning_probe FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? AND m.id=?",
        (r,n) -> new ProbeSnapshot(r.getLong(1), r.getString(2)==null?null:decode(r.getString(2), new TypeReference<ReasoningReport>() {})), user,id)
        .stream().findFirst().orElseThrow(ApiException::missing);
  }
  public boolean saveProbe(long user, String id, long revision, ReasoningReport report) {
    return jdbc.update("UPDATE ai_models SET reasoning_probe=?,probe_revision=probe_revision+1 WHERE id=? AND probe_revision=? AND provider_id IN (SELECT id FROM ai_providers WHERE user_id=?)",
        encode(report),id,revision,user)==1;
  }
  public void save(AiModel m, boolean create) {
    if (create) jdbc.update("INSERT INTO ai_models(id,provider_id,model_id,display_name,model_type,enabled,supports_streaming,supports_vision,supports_tools,supports_reasoning,context_window,max_output_tokens,temperature,top_p,sort_order) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",m.id(),m.providerId(),m.modelId(),m.displayName(),m.modelType(),m.enabled(),m.supportsStreaming(),m.supportsVision(),m.supportsTools(),m.supportsReasoning(),m.contextWindow(),m.maxOutputTokens(),m.temperature(),m.topP(),m.sortOrder());
    else jdbc.update("UPDATE ai_models SET model_id=?,display_name=?,model_type=?,enabled=?,supports_streaming=?,supports_vision=?,supports_tools=?,supports_reasoning=?,context_window=?,max_output_tokens=?,temperature=?,top_p=?,sort_order=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",m.modelId(),m.displayName(),m.modelType(),m.enabled(),m.supportsStreaming(),m.supportsVision(),m.supportsTools(),m.supportsReasoning(),m.contextWindow(),m.maxOutputTokens(),m.temperature(),m.topP(),m.sortOrder(),m.id());
    jdbc.update("UPDATE ai_models SET default_protocol=?,routing=?,test_status=NULL,last_test_at=NULL,last_test_error=NULL,reasoning_probe=NULL,probe_revision=probe_revision+1 WHERE id=?",
        m.routing().defaultProtocol()==null?null:m.routing().defaultProtocol().key(),encode(m.routing()),m.id());
  }
  public void deleteModel(long user, String id) { model(user,id); jdbc.update("DELETE FROM ai_models WHERE id=?",id); }
  public ModelPreferences preferences(long user){
    return jdbc.query("SELECT * FROM ai_user_preferences WHERE user_id=?",(r,i)->new ModelPreferences(
        r.getString("default_chat_model_id"),r.getString("default_vision_model_id"),r.getString("default_image_model_id"),
        r.getString("default_embedding_model_id"),r.getString("default_rerank_model_id"),r.getString("default_asr_model_id"),r.getString("default_ocr_model_id")),user)
        .stream().findFirst().orElse(new ModelPreferences(null,null,null,null,null,null,null));
  }
  public void savePreferences(long user,ModelPreferences p){
    setDefault(user,p.chat());
    jdbc.update("""
        UPDATE ai_user_preferences SET default_vision_model_id=?,default_image_model_id=?,default_embedding_model_id=?,
          default_rerank_model_id=?,default_asr_model_id=?,default_ocr_model_id=? WHERE user_id=?
        """,p.vision(),p.image(),p.embedding(),p.rerank(),p.asr(),p.ocr(),user);
  }
  public String defaultModel(long user) { return jdbc.query("SELECT default_chat_model_id FROM ai_user_preferences WHERE user_id=?", (rs,n)->rs.getString(1),user).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null); }
  public String defaultImage(long user) {
    return jdbc.query("SELECT default_image_model_id FROM ai_user_preferences WHERE user_id=?", (rs,n)->rs.getString(1),user)
        .stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
  }
  public void setDefaultImage(long user,String id,boolean selected) {
    if(!selected) {
      jdbc.update("UPDATE ai_user_preferences SET default_image_model_id=NULL WHERE user_id=? AND default_image_model_id=?",user,id);
      return;
    }
    jdbc.queryForObject("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",Long.class,user);
    jdbc.update("INSERT INTO ai_user_preferences(user_id,default_image_model_id) VALUES (?,?) ON DUPLICATE KEY UPDATE default_image_model_id=?",user,id,id);
  }
  public void setDefault(long user, String id) {
    jdbc.queryForObject("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",Long.class,user);
    jdbc.update("INSERT INTO ai_user_preferences(user_id,default_chat_model_id) VALUES (?,?) ON DUPLICATE KEY UPDATE default_chat_model_id=?",user,id,id);
  }
  public void clearTests(String providerId) {
    jdbc.update("UPDATE ai_models SET test_status=NULL,last_test_at=NULL,last_test_error=NULL,reasoning_probe=NULL,probe_revision=probe_revision+1 WHERE provider_id=?",providerId);
  }
  public void logTest(long user, String provider, String model, com.studyflow.model.dto.ModelDtos.TestResult r) {
    if(model!=null) jdbc.update("UPDATE ai_models SET test_status=?,last_test_at=?,last_test_error=? WHERE id=? AND provider_id=?",
        r.success()?"SUCCESS":"FAILED",java.sql.Timestamp.from(r.testedAt()),r.success()?null:r.message(),model,provider);
    jdbc.update("INSERT INTO ai_model_test_logs(id,user_id,provider_id,model_config_id,success,http_status,latency_ms,model_name,error_type,error_message,tested_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)", java.util.UUID.randomUUID().toString(),user,provider,model,r.success(),r.httpStatus(),r.latencyMs(),r.modelName(),r.errorType(),r.message(),java.sql.Timestamp.from(r.testedAt()));
  }
}
