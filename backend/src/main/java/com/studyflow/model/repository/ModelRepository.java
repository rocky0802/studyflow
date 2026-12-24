package com.studyflow.model.repository;

import com.studyflow.common.ApiException;
import com.studyflow.model.entity.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public class ModelRepository {
  private final JdbcTemplate jdbc;
  public ModelRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }
  private static final RowMapper<AiProvider> PROVIDER = (r,n) -> new AiProvider(r.getString("id"), r.getLong("user_id"), r.getString("name"), r.getString("provider_type"), r.getString("base_url"), r.getString("encrypted_key"), r.getString("endpoint_type"), r.getBoolean("enabled"), r.getInt("timeout_ms"), r.getTimestamp("created_at").toInstant(), r.getTimestamp("updated_at").toInstant());
  private static final RowMapper<AiModel> MODEL = (r,n) -> new AiModel(r.getString("id"), r.getString("provider_id"), r.getString("model_id"), r.getString("display_name"), r.getString("model_type"), r.getBoolean("enabled"), r.getObject("supports_streaming", Boolean.class), r.getObject("supports_vision", Boolean.class), r.getObject("supports_tools", Boolean.class), r.getObject("supports_reasoning", Boolean.class), r.getObject("context_window", Integer.class), r.getObject("max_output_tokens", Integer.class), r.getObject("temperature", Double.class), r.getObject("top_p", Double.class), r.getInt("sort_order"), r.getTimestamp("created_at").toInstant(), r.getTimestamp("updated_at").toInstant());
  public List<AiProvider> providers(long user) { return jdbc.query("SELECT * FROM ai_providers WHERE user_id=? ORDER BY created_at,id", PROVIDER, user); }
  public AiProvider provider(long user, String id) { return jdbc.query("SELECT * FROM ai_providers WHERE user_id=? AND id=?", PROVIDER, user, id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void save(AiProvider p, boolean create) {
    if (create) jdbc.update("INSERT INTO ai_providers(id,user_id,name,provider_type,base_url,encrypted_key,endpoint_type,enabled,timeout_ms) VALUES (?,?,?,?,?,?,?,?,?)", p.id(),p.userId(),p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),p.enabled(),p.timeoutMs());
    else jdbc.update("UPDATE ai_providers SET name=?,provider_type=?,base_url=?,encrypted_key=?,endpoint_type=?,enabled=?,timeout_ms=?,updated_at=CURRENT_TIMESTAMP WHERE id=? AND user_id=?", p.name(),p.providerType(),p.baseUrl(),p.encryptedKey(),p.endpointType(),p.enabled(),p.timeoutMs(),p.id(),p.userId());
  }
  public void deleteProvider(long user, String id) { provider(user,id); jdbc.update("DELETE FROM ai_providers WHERE user_id=? AND id=?", user,id); }
  public List<AiModel> models(long user) { return jdbc.query("SELECT m.* FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? ORDER BY m.sort_order,m.created_at,m.id", MODEL,user); }
  public AiModel model(long user, String id) { return jdbc.query("SELECT m.* FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? AND m.id=?",MODEL,user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void save(AiModel m, boolean create) {
    if (create) jdbc.update("INSERT INTO ai_models(id,provider_id,model_id,display_name,model_type,enabled,supports_streaming,supports_vision,supports_tools,supports_reasoning,context_window,max_output_tokens,temperature,top_p,sort_order) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",m.id(),m.providerId(),m.modelId(),m.displayName(),m.modelType(),m.enabled(),m.supportsStreaming(),m.supportsVision(),m.supportsTools(),m.supportsReasoning(),m.contextWindow(),m.maxOutputTokens(),m.temperature(),m.topP(),m.sortOrder());
    else jdbc.update("UPDATE ai_models SET model_id=?,display_name=?,model_type=?,enabled=?,supports_streaming=?,supports_vision=?,supports_tools=?,supports_reasoning=?,context_window=?,max_output_tokens=?,temperature=?,top_p=?,sort_order=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",m.modelId(),m.displayName(),m.modelType(),m.enabled(),m.supportsStreaming(),m.supportsVision(),m.supportsTools(),m.supportsReasoning(),m.contextWindow(),m.maxOutputTokens(),m.temperature(),m.topP(),m.sortOrder(),m.id());
  }
  public void deleteModel(long user, String id) { model(user,id); jdbc.update("DELETE FROM ai_models WHERE id=?",id); }
  public String defaultModel(long user) { return jdbc.query("SELECT default_chat_model_id FROM ai_user_preferences WHERE user_id=?", (rs,n)->rs.getString(1),user).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null); }
  public void setDefault(long user, String id) {
    jdbc.queryForObject("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",Long.class,user);
    if (jdbc.update("UPDATE ai_user_preferences SET default_chat_model_id=? WHERE user_id=?",id,user)==0) jdbc.update("INSERT INTO ai_user_preferences(user_id,default_chat_model_id) VALUES (?,?)",user,id);
  }
  public void logTest(long user, String provider, String model, com.studyflow.model.dto.ModelDtos.TestResult r) {
    jdbc.update("INSERT INTO ai_model_test_logs(id,user_id,provider_id,model_config_id,success,http_status,latency_ms,model_name,error_type,error_message,tested_at) VALUES (?,?,?,?,?,?,?,?,?,?,?)", java.util.UUID.randomUUID().toString(),user,provider,model,r.success(),r.httpStatus(),r.latencyMs(),r.modelName(),r.errorType(),r.message(),java.sql.Timestamp.from(r.testedAt()));
  }
}
