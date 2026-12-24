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
      INSERT INTO studyflow_bots(id,user_id,bot_code,name,description,protocol,model_id,system_prompt,actual_status,private_chat_enabled,group_chat_enabled,mention_required,context_max_messages)
      VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)
      """, id,user,code,p.name().strip(),blank(p.description()),protocol(p.protocol()),p.modelId(),blank(p.systemPrompt()),status,p.privateChatEnabled()==null||p.privateChatEnabled(),p.groupChatEnabled()==null||p.groupChatEnabled(),p.mentionRequired()==null||p.mentionRequired(),p.contextMessages()==null?8:Math.max(0,Math.min(30,p.contextMessages()))); }
  public void update(long user, String id, Patch p) { if (jdbc.update("""
      UPDATE studyflow_bots SET name=COALESCE(?,name),description=COALESCE(?,description),model_id=COALESCE(?,model_id),system_prompt=COALESCE(?,system_prompt),private_chat_enabled=COALESCE(?,private_chat_enabled),group_chat_enabled=COALESCE(?,group_chat_enabled),mention_required=COALESCE(?,mention_required),context_enabled=COALESCE(?,context_enabled),context_max_messages=COALESCE(?,context_max_messages),updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=? AND deleted_at IS NULL
      """,p.name(),p.description(),p.modelId(),p.systemPrompt(),p.privateChatEnabled(),p.groupChatEnabled(),p.mentionRequired(),p.contextEnabled(),p.contextMaxMessages(),id,user)!=1) throw ApiException.missing(); }
  public void remove(long user, String id) { get(user,id); jdbc.update("UPDATE studyflow_bots SET deleted_at=CURRENT_TIMESTAMP(3),actual_status='STOPPED',desired_state='STOPPED' WHERE id=? AND user_id=?",id,user); }
  public void status(String id, String desired, String actual) { jdbc.update("UPDATE studyflow_bots SET desired_state=?,actual_status=?,updated_at=CURRENT_TIMESTAMP(3),started_at=CASE WHEN ?='RUNNING' THEN COALESCE(started_at,CURRENT_TIMESTAMP(3)) ELSE started_at END WHERE id=?",desired,actual,actual,id); }
  public void heartbeat(String id) { jdbc.update("UPDATE studyflow_bots SET last_heartbeat_at=CURRENT_TIMESTAMP(3) WHERE id=?",id); }
  public void connection(String botId, Config c, String encryptedSecret, String encryptedToken) { jdbc.update("""
      INSERT INTO studyflow_bot_connections(id,bot_id,app_id,app_secret_encrypted,access_token_encrypted,endpoint,connection_mode,external_bot_id,updated_at) VALUES(?,?,?,?,?,?,?,?,CURRENT_TIMESTAMP(3))
      ON DUPLICATE KEY UPDATE app_id=VALUES(app_id),app_secret_encrypted=COALESCE(VALUES(app_secret_encrypted),app_secret_encrypted),access_token_encrypted=COALESCE(VALUES(access_token_encrypted),access_token_encrypted),endpoint=VALUES(endpoint),connection_mode=VALUES(connection_mode),external_bot_id=VALUES(external_bot_id),updated_at=CURRENT_TIMESTAMP(3)
      """,UUID.randomUUID().toString(),botId,c.appId(),encryptedSecret,encryptedToken,c.endpoint(),c.connectionMode(),c.externalBotId()); }
  public Config connection(long user,String id) { get(user,id); return jdbc.query("SELECT app_id,endpoint,connection_mode,external_bot_id FROM studyflow_bot_connections WHERE bot_id=?",(r,n)->new Config(r.getString(1),null,null,r.getString(2),r.getString(3),r.getString(4)),id).stream().findFirst().orElse(new Config(null,null,null,null,null,null)); }
  public String secret(String id, String field) { return jdbc.query("SELECT "+field+" FROM studyflow_bot_connections WHERE bot_id=?",(r,n)->r.getString(1),id).stream().findFirst().orElse(null); }
  public long owner(String id) { return jdbc.query("SELECT user_id FROM studyflow_bots WHERE id=? AND deleted_at IS NULL",(r,n)->r.getLong(1),id).stream().findFirst().orElseThrow(ApiException::missing); }
  public String systemPrompt(String id) { return jdbc.query("SELECT system_prompt FROM studyflow_bots WHERE id=? AND deleted_at IS NULL",(r,n)->r.getString(1),id).stream().findFirst().orElse(""); }
  public boolean hasExternalMessage(String botId, String externalId) { return externalId != null && jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_bot_messages WHERE bot_id=? AND external_message_id=?",Long.class,botId,externalId)>0; }
  public void message(String botId, String externalId, String senderId, String groupId, String direction, String chatType, String content, String status, String modelId, Long latency, String error) { jdbc.update("INSERT INTO studyflow_bot_messages(id,bot_id,external_message_id,external_sender_id,external_group_id,direction,chat_type,content,message_status,model_id,latency_ms,error_message,completed_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,CASE WHEN ? IN ('SENT','FAILED') THEN CURRENT_TIMESTAMP(3) ELSE NULL END)",UUID.randomUUID().toString(),botId,externalId,senderId,groupId,direction,chatType,content,status,modelId,latency,error,status); }
  public List<Capability> capabilities(long user,String id) { get(user,id); return jdbc.query("SELECT capability_code,enabled FROM studyflow_bot_capabilities WHERE bot_id=? ORDER BY capability_code",(r,n)->new Capability(r.getString(1),r.getBoolean(2),r.getBoolean(2)?"AVAILABLE":"DISABLED"),id); }
  public void saveCapabilities(long user,String id,List<Capability> values) { get(user,id); for(Capability c: values) jdbc.update("INSERT INTO studyflow_bot_capabilities(id,bot_id,capability_code,enabled,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP(3)) ON DUPLICATE KEY UPDATE enabled=VALUES(enabled),updated_at=CURRENT_TIMESTAMP(3)",UUID.randomUUID().toString(),id,c.code(),c.enabled()); }
  public void log(String botId,String level,String category,String message) { jdbc.update("INSERT INTO studyflow_bot_logs(id,bot_id,level,event_type,message) VALUES(?,?,?,?,?)",UUID.randomUUID().toString(),botId,level,category,message); }
  public List<LogView> logs(long user,String id) { get(user,id); return jdbc.query("SELECT id,bot_id,level,event_type,message,created_at FROM studyflow_bot_logs WHERE bot_id=? ORDER BY created_at DESC LIMIT 500",(r,n)->new LogView(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getTimestamp(6).toInstant()),id); }
  public List<LogView> allLogs(long user) { return jdbc.query("SELECT l.id,l.bot_id,l.level,l.event_type,l.message,l.created_at FROM studyflow_bot_logs l JOIN studyflow_bots b ON b.id=l.bot_id WHERE b.user_id=? AND b.deleted_at IS NULL ORDER BY l.created_at DESC LIMIT 500",(r,n)->new LogView(r.getString(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5),r.getTimestamp(6).toInstant()),user); }
  public List<MessageView> messages(long user,String id) { get(user,id); return jdbc.query("SELECT id,bot_id,direction,chat_type,content,message_status,model_id,latency_ms,created_at FROM studyflow_bot_messages WHERE bot_id=? ORDER BY created_at DESC LIMIT 500",(r,n)->messageView(r),id); }
  public List<MessageView> allMessages(long user) { return jdbc.query("SELECT m.id,m.bot_id,m.direction,m.chat_type,m.content,m.message_status,m.model_id,m.latency_ms,m.created_at FROM studyflow_bot_messages m JOIN studyflow_bots b ON b.id=m.bot_id WHERE b.user_id=? AND b.deleted_at IS NULL ORDER BY m.created_at DESC LIMIT 500",(r,n)->messageView(r),user); }
  public Statistics statistics(long user) { long total=jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_bots WHERE user_id=? AND deleted_at IS NULL",Long.class,user); long online=jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_bots WHERE user_id=? AND deleted_at IS NULL AND actual_status='RUNNING'",Long.class,user); long today=jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_bot_messages m JOIN studyflow_bots b ON b.id=m.bot_id WHERE b.user_id=? AND m.created_at>=CURRENT_DATE",Long.class,user); Long avg=jdbc.queryForObject("SELECT AVG(latency_ms) FROM studyflow_bot_messages m JOIN studyflow_bots b ON b.id=m.bot_id WHERE b.user_id=? AND m.created_at>=CURRENT_TIMESTAMP-INTERVAL 24 HOUR AND m.message_status='SENT'",Long.class,user); return new Statistics(total,online,today,avg); }
  public BotStatistics statistics(long user, String id) {
    get(user, id);
    return jdbc.queryForObject("SELECT COUNT(*),COALESCE(SUM(message_status='SENT'),0),COALESCE(SUM(message_status='FAILED'),0),COALESCE(SUM(input_tokens),0),COALESCE(SUM(output_tokens),0),AVG(CASE WHEN message_status='SENT' THEN latency_ms END) FROM studyflow_bot_messages WHERE bot_id=?", (r,n) -> new BotStatistics(r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4),r.getLong(5),r.getObject(6,Long.class)), id);
  }
  public BotView view(java.sql.ResultSet r) throws java.sql.SQLException { return new BotView(r.getString("id"),r.getString("name"),r.getString("description"),"ONEBOT_11".equals(r.getString("protocol"))?"onebot11":"qq-official",r.getString("bot_code"),r.getString("actual_status").toLowerCase(Locale.ROOT),r.getString("model_id"),r.getString("capability_codes")==null?List.of():Arrays.stream(r.getString("capability_codes").split(",")).filter(s->!s.isBlank()).map(String::toLowerCase).toList(),r.getBoolean("private_chat_enabled"),r.getBoolean("group_chat_enabled"),r.getBoolean("mention_required"),instant(r.getTimestamp("started_at")),instant(r.getTimestamp("last_heartbeat_at")),instant(r.getTimestamp("created_at")),instant(r.getTimestamp("updated_at"))); }
  private static Instant instant(Timestamp t){return t==null?null:t.toInstant();} private static String blank(String v){return v==null||v.isBlank()?null:v.strip();} private static String protocol(String p){return "onebot11".equalsIgnoreCase(p)?"ONEBOT_11":"QQ_OFFICIAL";}
  private static MessageView messageView(java.sql.ResultSet r) throws java.sql.SQLException { String direction=r.getString("direction"); String status=r.getString("message_status"); return new MessageView(r.getString("id"),r.getString("bot_id"),direction==null?"":direction.toLowerCase(Locale.ROOT),r.getString("chat_type"),r.getString("content"),"SENT".equalsIgnoreCase(status)?"success":"FAILED".equalsIgnoreCase(status)?"failed":"pending",r.getString("model_id"),r.getObject("latency_ms",Long.class),r.getTimestamp("created_at").toInstant()); }
}
