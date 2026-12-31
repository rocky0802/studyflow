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
  public void lock(long user,String id) {
    if(jdbc.queryForList("SELECT id FROM chat_conversations WHERE user_id=? AND id=? FOR UPDATE",String.class,user,id).isEmpty()) throw ApiException.missing();
  }
  private static final RowMapper<Conversation> CONVERSATION=(r,n)->new Conversation(r.getString("id"),r.getLong("user_id"),r.getString("title"),r.getString("model_config_id"),r.getString("system_prompt"),r.getBoolean("pinned"),r.getString("head_message_id"),r.getString("active_job_id"),r.getTimestamp("created_at").toInstant(),r.getTimestamp("updated_at").toInstant());
  private static final RowMapper<ChatMessage> MESSAGE=(r,n)->new ChatMessage(r.getString("id"),r.getString("conversation_id"),r.getString("parent_message_id"),r.getString("role"),r.getString("content"),r.getString("reasoning_content"),r.getString("model_config_id"),r.getString("model_name"),r.getString("status"),r.getObject("prompt_tokens",Integer.class),r.getObject("completion_tokens",Integer.class),r.getObject("total_tokens",Integer.class),r.getString("error_message"),
    r.getTimestamp("created_at").toInstant(),
    r.getTimestamp("updated_at").toInstant(),ChatMessage.MessageType.valueOf(r.getString("message_type")),r.getString("image_task_id"),List.of(),null,List.of(),sources(r.getString("web_sources")),r.getString("web_search_notice"),
    r.getString("reasoning_effort"),r.getObject("reasoning_tokens",Integer.class),r.getString("request_model_id"),r.getString("request_protocol"),
    r.getString("reasoning_parameters"),r.getObject("first_text_ms",Long.class),r.getObject("elapsed_ms",Long.class));
  private static final com.fasterxml.jackson.databind.ObjectMapper JSON=new com.fasterxml.jackson.databind.ObjectMapper();
  private static List<com.studyflow.chat.dto.ChatTools.Source> sources(String raw){
    if(raw==null)return List.of();
    try{return JSON.readValue(raw,new com.fasterxml.jackson.core.type.TypeReference<>(){});}
    catch(java.io.IOException e){com.studyflow.logging.Events.warn("chat","history_decode_failed",e);return List.of();}
  }
  public void sources(String id,String task,String value){
    if(jdbc.update("UPDATE chat_messages SET web_sources=? WHERE id=? AND generation_id=? AND status='generating'",value,id,task)!=1)
      throw ApiException.invalid("生成任务已结束");
  }
  public void searchNotice(String id,String task,String value){
    if(jdbc.update("UPDATE chat_messages SET web_search_notice=? WHERE id=? AND generation_id=? AND status='generating'",value,id,task)!=1)
      throw ApiException.invalid("生成任务已结束");
  }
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
    jdbc.update("UPDATE chat_messages SET status='failed',error_message='生成进程已中断',updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND image_task_id IS NULL AND status IN ('pending','generating')",id);
  }
  public void release(String conversation,String task) { jdbc.update("UPDATE chat_conversations SET active_job_id=NULL,active_since=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=? AND active_job_id=?",conversation,task); }
  public void start(String conversation,String message,String job,String effort,String model,String protocol,String parameters){
    jdbc.update("UPDATE chat_messages SET generation_id=?,reasoning_effort=?,request_model_id=?,request_protocol=?,reasoning_parameters=? WHERE conversation_id=? AND id=?",job,effort,model,protocol,parameters,conversation,message);
  }
  public boolean owns(String conversation,String job){
    int updated=jdbc.update("UPDATE chat_conversations SET active_since=CURRENT_TIMESTAMP(3) WHERE id=? AND active_job_id=?",conversation,job);
    // Some JDBC configurations return changed rows instead of matched rows within one millisecond.
    return updated==1||!jdbc.queryForList("SELECT id FROM chat_conversations WHERE id=? AND active_job_id=?",String.class,conversation,job).isEmpty();
  }
  public void progress(String conversation,String id,String job,String content,String reasoning){
    jdbc.update("UPDATE chat_messages SET content=?,reasoning_content=?,updated_at=CURRENT_TIMESTAMP(3) WHERE conversation_id=? AND id=? AND generation_id=? AND status='generating'",content,reasoning,conversation,id,job);
  }
  public void started(String message,String job){
    jdbc.update("UPDATE chat_messages SET generation_started_at=CURRENT_TIMESTAMP(3) WHERE id=? AND generation_id=? AND status='generating'",message,job);
  }
  /** Caller holds a short transaction. Lock expired conversation rows before repairing messages. */
  public void reapExpired(long user) {
    var expired=jdbc.query("SELECT id FROM chat_conversations WHERE user_id=? AND active_job_id IS NOT NULL AND active_since<? FOR UPDATE",(rs,n)->rs.getString(1),user,Timestamp.from(Instant.now().minusSeconds(240)));
    for(String id:expired) {
      for(String job:jdbc.queryForList("SELECT id FROM agent_execution WHERE user_id=? AND conversation_id=? AND status='running'",String.class,user,id)){
        jdbc.update("UPDATE agent_confirmation SET status='expired' WHERE task_id=? AND status='waiting'",job);
        jdbc.update("""
            UPDATE agent_tool_execution SET status='uncertain',summary='已授权操作中断，请先核实结果，未自动重试',ended_at=CURRENT_TIMESTAMP
            WHERE task_id=? AND status='running' AND step_no IN (SELECT step_no FROM agent_confirmation WHERE task_id=? AND status IN ('approved','automatic'))
            """,job,job);
        jdbc.update("UPDATE agent_tool_execution SET status='interrupted',summary='任务中断，未继续执行',ended_at=CURRENT_TIMESTAMP WHERE task_id=? AND ended_at IS NULL",job);
        var terminal=com.studyflow.agent.AgentStore.terminalStatus(jdbc,job,"interrupted");
        jdbc.update("UPDATE agent_execution SET status=?,ended_at=CURRENT_TIMESTAMP WHERE id=?",terminal,job);
        jdbc.update("UPDATE chat_messages SET status='failed',error_message='智能体已中断，请核实已执行步骤，避免重复提交',updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND generation_id=? AND status IN ('pending','generating')",id,job);
      }
      jdbc.update("UPDATE chat_messages SET status='failed',error_message='生成进程已中断，请重新生成',updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND image_task_id IS NULL AND status IN ('pending','generating')",id);
      jdbc.update("UPDATE chat_conversations SET active_job_id=NULL,active_since=NULL,updated_at=CURRENT_TIMESTAMP WHERE id=?",id);
    }
  }
  public void head(String conversation,String message) { jdbc.update("UPDATE chat_conversations SET head_message_id=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",message,conversation); }
  public void titleIfNew(String conversation,String content) { jdbc.update("UPDATE chat_conversations SET title=? WHERE id=? AND title='新对话'",content.codePoints().limit(36).collect(StringBuilder::new,StringBuilder::appendCodePoint,StringBuilder::append).toString(),conversation); }
  public void insert(String id,String conversation,String parent,String role,String content,String model,String modelName,String status) { jdbc.update("INSERT INTO chat_messages(id,conversation_id,parent_message_id,role,content,model_config_id,model_name,status) VALUES (?,?,?,?,?,?,?,?)",id,conversation,parent,role,content,model,modelName,status); }
  public ChatMessage message(String conversation,String id) { return jdbc.query("SELECT * FROM chat_messages WHERE conversation_id=? AND id=?",MESSAGE,conversation,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public String conversationForMessage(long user,String id) { return jdbc.query("SELECT m.conversation_id FROM chat_messages m JOIN chat_conversations c ON c.id=m.conversation_id WHERE c.user_id=? AND m.id=?",(rs,n)->rs.getString(1),user,id).stream().findFirst().orElseThrow(ApiException::missing); }
  public void finish(String conversation,String id,String content,String reasoning,String status,Usage usage,String error,Long firstText,Long elapsed) {
    jdbc.update("UPDATE chat_messages SET content=?,reasoning_content=?,status=?,prompt_tokens=?,completion_tokens=?,total_tokens=?,reasoning_tokens=?,error_message=?,first_text_ms=?,elapsed_ms=?,updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND id=?",
        content,reasoning,status,usage==null?null:usage.promptTokens(),usage==null?null:usage.completionTokens(),
        usage==null?null:usage.totalTokens(),usage==null?null:usage.reasoningTokens(),error,firstText,elapsed,conversation,id);
  }
  // Only appending the pair needs the conversation lock; image inference has its own lease.
  public String appendImage(long user,String conversation,String task,String prompt,String model,String name) {
    claim(user,conversation,task);
    String question=UUID.randomUUID().toString(),answer=UUID.randomUUID().toString();
    insert(question,conversation,get(user,conversation).headMessageId(),"user",prompt,model,name,"completed");
    insert(answer,conversation,question,"assistant","",model,name,"generating");
    jdbc.update("UPDATE chat_messages SET image_task_id=?,message_type=CASE WHEN role='assistant' THEN 'IMAGE' ELSE 'TEXT' END WHERE id IN (?,?)",task,question,answer);
    head(conversation,answer);titleIfNew(conversation,prompt);release(conversation,task);
    return question;
  }
  public void finishImage(String conversation,String task,String status,String error) {
    jdbc.update("UPDATE chat_messages SET status=?,message_type=?,error_message=?,updated_at=CURRENT_TIMESTAMP WHERE conversation_id=? AND image_task_id=? AND role='assistant'",
        status,"completed".equals(status)?"IMAGE":"ERROR",error,conversation,task);
  }
  /** Follow parent pointers, not creation timestamps. Sibling/failed replies never become context. */
  public List<ChatMessage> branch(String conversation,String head,int limit) {
    List<ChatMessage> reverse=new ArrayList<>();Set<String> visited=new HashSet<>();String id=head;
    while(id!=null&&reverse.size()<limit&&visited.add(id)) { ChatMessage m=message(conversation,id);reverse.add(m);id=m.parentMessageId(); }
    Collections.reverse(reverse);return reverse;
  }
}
