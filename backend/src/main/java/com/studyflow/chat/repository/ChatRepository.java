package com.studyflow.chat.repository;

import com.studyflow.chat.entity.*;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient.Usage;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
public class ChatRepository {
  private final JdbcTemplate jdbc;
  public ChatRepository(JdbcTemplate jdbc) { this.jdbc=jdbc; }
  private static final RowMapper<Conversation> CONVERSATION=(r,n)->new Conversation(r.getString("id"),r.getLong("user_id"),r.getString("title"),r.getString("model_config_id"),r.getString("system_prompt"),r.getBoolean("pinned"),r.getString("head_message_id"),r.getString("active_job_id"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant());
  private static final RowMapper<ChatMessage> MESSAGE=(r,n)->new ChatMessage(r.getString("id"),r.getString("conversation_id"),r.getString("parent_message_id"),r.getString("role"),r.getString("content"),r.getString("reasoning_content"),r.getString("model_config_id"),r.getString("model_name"),r.getString("status"),r.getObject("prompt_tokens",Integer.class),r.getObject("completion_tokens",Integer.class),r.getObject("total_tokens",Integer.class),r.getString("error_message"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant());
  public Conversation get(long user,String id) { return jdbc.query("SELECT * FROM chat_conversations WHERE user_id=? AND id=?",CONVERSATION,user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public List<Conversation> list(long user,String keyword,int page,int size) { return jdbc.query("SELECT * FROM chat_conversations WHERE user_id=? AND LOWER(title) LIKE ? ESCAPE '!' ORDER BY pinned DESC,updated_at DESC,id DESC LIMIT ? OFFSET ?",CONVERSATION,user,like(keyword),size,(page-1)*size); }
  public long count(long user,String keyword) { return Objects.requireNonNull(jdbc.queryForObject("SELECT COUNT(*) FROM chat_conversations WHERE user_id=? AND LOWER(title) LIKE ? ESCAPE '!'",Long.class,user,like(keyword))); }
  private String like(String keyword) { return "%"+(keyword==null?"":keyword.toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_"))+"%"; }
  public void create(long user,String id,String title,String model,String prompt) { jdbc.update("INSERT INTO chat_conversations(id,user_id,title,model_config_id,system_prompt) VALUES (?,?,?,?,?)",id,user,title,model,prompt); }
  public void update(long user,String id,String title,String model,String prompt,boolean pinned) { if(jdbc.update("UPDATE chat_conversations SET title=?,model_config_id=?,system_prompt=?,pinned=?,updated_at=CURRENT_TIMESTAMP WHERE id=? AND user_id=? AND active_job_id IS NULL",title,model,prompt,pinned,id,user)!=1) throw new ApiException(409,"GENERATION_ACTIVE","生成期间不能修改会话，请先停止生成"); }
  public void delete(long user,String id) { get(user,id);if(jdbc.update("DELETE FROM chat_conversations WHERE user_id=? AND id=? AND active_job_id IS NULL",user,id)!=1) throw new ApiException(409,"GENERATION_ACTIVE","请先停止当前生成任务再删除会话"); }
  public void claim(long user,String id,String task) {
    get(user,id);
    // Stale leases survive process restarts but cannot block a conversation forever.
    if(jdbc.update("UPDATE chat_conversations SET active_job_id=?,active_since=CURRENT_TIMESTAMP WHERE id=? AND user_id=? AND (active_job_id IS NULL OR active_since<?)",task,id,user,Timestamp.from(Instant.now().minusSeconds(240)))!=1) throw new ApiException(409,"GENERATION_ACTIVE","当前会话已有生成任务，请等待或停止");
    jdbc.update("UPDATE chat_messages SET status='failed',error_message='生成进程已中断',updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND status IN ('pending','generating')",id);
  }
  public void release(String conversation,String task) { jdbc.update("UPDATE chat_conversations SET active_job_id=NULL,active_since=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=? AND active_job_id=?",conversation,task); }
  /** Caller holds a short transaction. Lock expired conversation rows before repairing messages. */
  public void reapExpired(long user) {
    var expired=jdbc.query("SELECT id FROM chat_conversations WHERE user_id=? AND active_job_id IS NOT NULL AND active_since<? FOR UPDATE",(rs,n)->rs.getString(1),user,Timestamp.from(Instant.now().minusSeconds(240)));
    for(String id:expired) {
      jdbc.update("UPDATE chat_messages SET status='failed',error_message='生成进程已中断，请重新生成',updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND status IN ('pending','generating')",id);
      jdbc.update("UPDATE chat_conversations SET active_job_id=NULL,active_since=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
    }
  }
  public void head(String conversation,String message) { jdbc.update("UPDATE chat_conversations SET head_message_id=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",message,conversation); }
  public void titleIfNew(String conversation,String content) { jdbc.update("UPDATE chat_conversations SET title=? WHERE id=? AND title='新对话'",content.codePoints().limit(36).collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString(),conversation); }
  public void insert(String id,String conversation,String parent,String role,String content,String model,String modelName,String status) { jdbc.update("INSERT INTO chat_messages(id,conversation_id,parent_message_id,role,content,model_config_id,model_name,status) VALUES (?,?,?,?,?,?,?,?)",id,conversation,parent,role,content,model,modelName,status); }
  public ChatMessage message(String conversation,String id) { return jdbc.query("SELECT * FROM chat_messages WHERE conversation_id=? AND id=?",MESSAGE,conversation,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public String conversationForMessage(long user,String id) { return jdbc.query("SELECT m.conversation_id FROM chat_messages m JOIN chat_conversations c ON c.id=m.conversation_id WHERE c.user_id=? AND m.id=?",(rs,n)->rs.getString(1),user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void finish(String conversation,String id,String content,String reasoning,String status,Usage usage,String error) { jdbc.update("UPDATE chat_messages SET content=?,reasoning_content=?,status=?,prompt_tokens=?,completion_tokens=?,total_tokens=?,error_message=?,updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND id=?",content,reasoning,status,usage==null?null:usage.promptTokens(),usage==null?null:usage.completionTokens(),usage==null?null:usage.totalTokens(),error,conversation,id); }
  /** Follow parent pointers, not creation timestamps. Sibling/failed replies never become context. */
  public List<ChatMessage> branch(String conversation,String head,int limit) {
    List<ChatMessage> reverse=new ArrayList<>();Set<String> visited=new HashSet<>();String id=head;
    while(id!=null&&reverse.size()<limit&&visited.add(id)) { ChatMessage m=message(conversation,id);reverse.add(m);id=m.parentMessageId(); }
    Collections.reverse(reverse);return reverse;
  }
}
