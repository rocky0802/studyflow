package com.studyflow.bot;

import com.studyflow.common.ApiException;
import com.studyflow.bot.BotDtos.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class BotRepository {
  private final JdbcTemplate jdbc;
  public BotRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  record Contact(String type,String openId,Instant lastSeen) {}
  List<Contact> contacts(long user,String bot,String type) {
    return jdbc.query("""
        SELECT target,MAX(seen) FROM (
          SELECT CASE WHEN m.chat_type='group' THEN m.external_group_id ELSE m.external_sender_id END AS target,m.created_at AS seen
          FROM studyflow_bot_messages m JOIN studyflow_bots b ON b.id=m.bot_id
          WHERE b.user_id=? AND b.id=? AND b.deleted_at IS NULL AND m.chat_type=?
            AND m.direction='incoming' AND m.message_status IN ('SUCCESS','FAILED','PROCESSING')
        ) contacts WHERE target IS NOT NULL AND target<>'' GROUP BY target ORDER BY MAX(seen) DESC LIMIT 10
        """,(r,n)->new Contact(type,r.getString(1),r.getTimestamp(2).toInstant()),user,bot,type);
  }

  public List<BotView> list(long user) { return jdbc.query("""
      SELECT b.*, GROUP_CONCAT(CASE WHEN c.enabled THEN c.capability_code END) AS capability_codes
      FROM studyflow_bots b LEFT JOIN studyflow_bot_capabilities c ON c.bot_id=b.id
      WHERE b.user_id=? AND b.deleted_at IS NULL GROUP BY b.id ORDER BY b.created_at DESC
      """, (r,n)->view(r), user); }
  public BotView get(long user, String id) { return jdbc.query("""
      SELECT b.*, GROUP_CONCAT(CASE WHEN c.enabled THEN c.capability_code END) AS capability_codes
      FROM studyflow_bots b LEFT JOIN studyflow_bot_capabilities c ON c.bot_id=b.id
      WHERE b.user_id=? AND b.id=? AND b.deleted_at IS NULL GROUP BY b.id
      """, (r,n)->view(r), user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void insert(long user, String id, String code, Create p, String status) { jdbc.update("""
      INSERT INTO studyflow_bots(id,user_id,bot_code,name,description,protocol,model_id,system_prompt,actual_status,private_chat_enabled,group_chat_enabled,mention_required,context_max_messages,reply_language,max_reply_length)
      VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
      """, id,user,code,p.name().strip(),blank(p.description()),protocol(p.protocol()),blank(p.modelId()),blank(p.systemPrompt()),status,p.privateChatEnabled()==null||p.privateChatEnabled(),p.groupChatEnabled()==null||p.groupChatEnabled(),p.mentionRequired()==null||p.mentionRequired(),p.contextMessages()==null?8:Math.max(0,Math.min(30,p.contextMessages())),language(p.replyLanguage()),replyLength(p.maxReplyLength())); }
  public void update(long user, String id, Patch p) { if (jdbc.update("""
      UPDATE studyflow_bots SET name=COALESCE(?,name),description=COALESCE(?,description),model_id=NULLIF(COALESCE(?,model_id),''),system_prompt=COALESCE(?,system_prompt),private_chat_enabled=COALESCE(?,private_chat_enabled),group_chat_enabled=COALESCE(?,group_chat_enabled),mention_required=COALESCE(?,mention_required),context_enabled=COALESCE(?,context_enabled),context_max_messages=COALESCE(?,context_max_messages),reply_language=COALESCE(?,reply_language),max_reply_length=COALESCE(?,max_reply_length),updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=? AND deleted_at IS NULL
      """,p.name(),p.description(),p.modelId()==null?null:p.modelId().strip(),p.systemPrompt(),p.privateChatEnabled(),p.groupChatEnabled(),p.mentionRequired(),p.contextEnabled(),p.contextMaxMessages(),p.replyLanguage()==null?null:language(p.replyLanguage()),p.maxReplyLength()==null?null:replyLength(p.maxReplyLength()),id,user)!=1) throw ApiException.missing(); }
  public void remove(long user, String id) { get(user,id); jdbc.update("UPDATE studyflow_bots SET deleted_at=CURRENT_TIMESTAMP(3),actual_status='STOPPED',desired_state='STOPPED' WHERE id=? AND user_id=?",id,user); }
  public void status(String id, String desired, String actual) { jdbc.update("UPDATE studyflow_bots SET desired_state=?,actual_status=?,updated_at=CURRENT_TIMESTAMP(3),started_at=CASE WHEN ?='RUNNING' THEN CURRENT_TIMESTAMP(3) ELSE started_at END WHERE id=? AND deleted_at IS NULL",desired,actual,actual,id); }
  public void connected(String id) {
    jdbc.update("UPDATE studyflow_bots SET actual_status='RUNNING',started_at=CURRENT_TIMESTAMP(3),last_heartbeat_at=NULL WHERE id=? AND desired_state='RUNNING' AND deleted_at IS NULL",id);
  }
  public void disconnected(String id) {
    jdbc.update("UPDATE studyflow_bots SET actual_status='ERROR' WHERE id=? AND desired_state='RUNNING' AND deleted_at IS NULL",id);
  }
  public List<String> enabledOfficial() {
    return jdbc.queryForList("SELECT id FROM studyflow_bots WHERE deleted_at IS NULL AND protocol='QQ_OFFICIAL' AND desired_state='RUNNING'",String.class);
  }
  String gatewayFailure(String id,String fallback) {
    return jdbc.query("SELECT last_error_message FROM studyflow_bot_connections WHERE bot_id=? AND auth_status='FAILED' AND last_error_message IS NOT NULL",(r,n)->r.getString(1),id).stream().findFirst().orElse(fallback);
  }
  public void heartbeat(String id) { jdbc.update("UPDATE studyflow_bots SET last_heartbeat_at=CURRENT_TIMESTAMP(3) WHERE id=?",id); }
  public void connection(String botId, Config c, String encryptedSecret, String encryptedToken) { jdbc.update("""
      INSERT INTO studyflow_bot_connections(id,bot_id,app_id,app_secret_encrypted,access_token_encrypted,endpoint,connection_mode,external_bot_id,environment,callback_key,signature_public_key,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP(3))
      ON DUPLICATE KEY UPDATE app_id=COALESCE(VALUES(app_id),app_id),app_secret_encrypted=COALESCE(VALUES(app_secret_encrypted),app_secret_encrypted),access_token_encrypted=COALESCE(VALUES(access_token_encrypted),access_token_encrypted),endpoint=VALUES(endpoint),connection_mode=VALUES(connection_mode),external_bot_id=COALESCE(VALUES(external_bot_id),external_bot_id),environment=COALESCE(VALUES(environment),environment),signature_public_key=COALESCE(VALUES(signature_public_key),signature_public_key),updated_at=CURRENT_TIMESTAMP(3)
      """,UUID.randomUUID().toString(),botId,c.appId(),encryptedSecret,encryptedToken,c.endpoint(),c.connectionMode(),c.externalBotId(),c.environment()==null?"production":c.environment(),UUID.randomUUID().toString().replace("-",""),c.signaturePublicKey() ); }
  public Config connection(long user,String id) { get(user,id); return jdbc.query("SELECT app_id,endpoint,connection_mode,external_bot_id,environment,callback_key,auth_status,callback_status,signature_public_key FROM studyflow_bot_connections WHERE bot_id=?",(r,n)->new Config(r.getString(1),null,null,r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getString(9)),id).stream().findFirst().orElse(new Config(null,null,null,null,null,null,"production",null,"NOT_VERIFIED","NOT_CONFIGURED",null)); }
  public String secret(String id, String field) { return jdbc.query("SELECT "+field+" FROM studyflow_bot_connections WHERE bot_id=?",(r,n)->r.getString(1),id).stream().filter(Objects::nonNull).findFirst().orElse(null); }
  public long owner(String id) { return jdbc.query("SELECT user_id FROM studyflow_bots WHERE id=? AND deleted_at IS NULL",(r,n)->r.getLong(1),id).stream().findFirst().orElseThrow(ApiException::missing); }
  public String callbackKey(String id) { return jdbc.query("SELECT callback_key FROM studyflow_bot_connections WHERE bot_id=?",(r,n)->r.getString(1),id).stream().filter(Objects::nonNull).findFirst().orElse(null); }
  public void authStatus(String botId, String status, String errorCode, String errorMessage) { jdbc.update("UPDATE studyflow_bot_connections SET auth_status=?,last_error_code=?,last_error_message=?,updated_at=CURRENT_TIMESTAMP(3) WHERE bot_id=?",status,errorCode,errorMessage,botId); }
  public void callbackStatus(String botId, String status, String errorCode, String errorMessage) { jdbc.update("UPDATE studyflow_bot_connections SET callback_status=?,last_error_code=?,last_error_message=?,last_event_at=CASE WHEN ?='RECEIVING' THEN CURRENT_TIMESTAMP(3) ELSE last_event_at END,updated_at=CURRENT_TIMESTAMP(3) WHERE bot_id=?",status,errorCode,errorMessage,status,botId); }
  public String botIdByCallbackKey(String key) { return jdbc.query("SELECT bot_id FROM studyflow_bot_connections WHERE callback_key=?",(r,n)->r.getString(1),key).stream().findFirst().orElseThrow(ApiException::missing); }
  public String systemPrompt(String id) { return jdbc.query("SELECT COALESCE(system_prompt, '') FROM studyflow_bots WHERE id=? AND deleted_at IS NULL",(r,n)->r.getString(1),id).stream().findFirst().orElse(""); }
  public List<Capability> capabilities(long user,String id) { get(user,id); return jdbc.query("SELECT capability_code,enabled FROM studyflow_bot_capabilities WHERE bot_id=? ORDER BY capability_code",(r,n)->new Capability(r.getString(1),r.getBoolean(2),r.getBoolean(2)?"AVAILABLE":"DISABLED"),id); }
  public void saveCapabilities(long user,String id,List<Capability> values) { get(user,id); for(Capability c: values) jdbc.update("INSERT INTO studyflow_bot_capabilities(id,bot_id,capability_code,enabled,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE enabled=VALUES(enabled),updated_at=CURRENT_TIMESTAMP(3)",UUID.randomUUID().toString(),id,c.code(),c.enabled()); }
  public void log(String botId,String level,String category,String message) {
    var severity=switch(level){case "ERROR" -> org.slf4j.event.Level.ERROR;case "WARN" -> org.slf4j.event.Level.WARN;
      case "DEBUG" -> org.slf4j.event.Level.DEBUG;default -> org.slf4j.event.Level.INFO;};
    com.studyflow.logging.Events.write(BotRepository.class,severity,"bot",category,null,"botId",botId);
    jdbc.update("INSERT INTO studyflow_bot_logs(id,bot_id,level,event_type,message) VALUES(?,?,?,?,?)",UUID.randomUUID().toString(),botId,level,category,message);
  }
  public BotView view(java.sql.ResultSet r) throws java.sql.SQLException {
    String protocol=switch(r.getString("protocol")){case "ONEBOT_11"->"onebot11";case "QQ_OFFICIAL"->"qq-official";default->"unknown";};
    return new BotView(r.getString("id"),r.getString("name"),r.getString("description"),protocol,r.getString("bot_code"),r.getString("actual_status").toLowerCase(Locale.ROOT),r.getString("model_id"),r.getString("capability_codes")==null?List.of():Arrays.stream(r.getString("capability_codes").split(",")).filter(s->!s.isBlank()).map(String::toLowerCase).toList(),r.getBoolean("private_chat_enabled"),r.getBoolean("group_chat_enabled"),r.getBoolean("mention_required"),instant(r.getTimestamp("started_at")),instant(r.getTimestamp("last_heartbeat_at")),instant(r.getTimestamp("created_at")),instant(r.getTimestamp("updated_at")),r.getString("desired_state"),null);
  }
  private static Instant instant(Timestamp t){return t==null?null:t.toInstant();} private static String blank(String v){return v==null||v.isBlank()?null:v.strip();} private static String protocol(String p){return "onebot11".equalsIgnoreCase(p.replace("_",""))?"ONEBOT_11":"QQ_OFFICIAL";}
  private static String language(String v){return v==null||v.isBlank()?"中文":v.strip();} private static int replyLength(Integer v){return v==null?1200:Math.max(200,Math.min(8000,v));}
}
