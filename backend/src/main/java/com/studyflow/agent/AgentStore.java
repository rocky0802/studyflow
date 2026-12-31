package com.studyflow.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.chat.stream.GenerationTask;
import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@Service
public class AgentStore {
  private final JdbcTemplate db;
  private final Map<String,Pending> pending=new ConcurrentHashMap<>();
  private final ObjectMapper json;
  public AgentStore(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
  public record Confirmation(String id,Instant expiresAt,Map<String,Object> preview) {}
  private enum Decision { APPROVED, REJECTED, CONFLICT }
  private record Pending(GenerationTask task,int step,Confirmation confirmation,CompletableFuture<Decision> answer) {}
  private static ApiException conflict(){
    return new ApiException(409,"AGENT_CONFIRMATION_CONFLICT","确认已处理或已过期，请核实执行记录");
  }
  public record Step(String taskId,String messageId,String taskStatus,int step,String tool,String status,
                     String summary,String resourceId,Instant startedAt,Instant endedAt,Confirmation confirmation,JsonNode card) {}

  public void create(GenerationTask t){
    db.update("INSERT INTO agent_execution(id,user_id,conversation_id,message_id,status) VALUES(?,?,?,?,'running')",t.id,t.userId,t.conversationId,t.messageId);
  }
  public void finish(GenerationTask t,String state){
    t.agentStatus=terminalStatus(db,t.id,state);
    db.update("UPDATE agent_execution SET status=?,ended_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=? AND status='running'",t.agentStatus,t.id,t.userId);
  }
  public static String terminalStatus(JdbcTemplate db,String task,String state){
    if("completed".equals(state))return state;
    var writes=db.queryForList("""
        SELECT s.status FROM agent_tool_execution s JOIN agent_confirmation c
          ON s.task_id=c.task_id AND s.step_no=c.step_no
        WHERE s.task_id=? AND c.status IN ('approved','automatic')
        """,String.class,task);
    if(writes.contains("uncertain"))return "uncertain";
    if(writes.contains("completed"))return "partial";
    if("stopped".equals(state)||"failed".equals(state)){
      var last=db.queryForList("SELECT status FROM agent_tool_execution WHERE task_id=? ORDER BY step_no DESC LIMIT 1",String.class,task);
      if(!last.isEmpty()&&Set.of("rejected","expired").contains(last.get(0)))return last.get(0);
    }
    return state;
  }
  public void event(GenerationTask t,String name,int step,String tool,String status){
    t.event(name,Map.of("taskId",t.id,"conversationId",t.conversationId,"messageId",t.messageId,"sequence",++t.agentSequence,
        "step",step,"toolExecutionId",step==0?"":t.id+":"+step,"tool",tool,"status",status,"timestamp",Instant.now()));
  }
  void round(GenerationTask t,int round){
    if(db.update("UPDATE agent_execution SET rounds=? WHERE id=? AND user_id=? AND status='running'",round,t.id,t.userId)!=1)throw ApiException.invalid("任务已失效");
    event(t,"agent_planning",0,"","running");
  }
  void start(GenerationTask t,int n,String name){
    db.update("INSERT INTO agent_tool_execution(task_id,step_no,tool,status) VALUES(?,?,?,'running')",t.id,n,name);
    event(t,"tool_started",n,name,"running");
  }
  void end(GenerationTask t,int n,String name,String state,String summary,String resource,String card){
    db.update("UPDATE agent_tool_execution SET status=?,summary=?,resource_id=?,result_json=?,ended_at=CURRENT_TIMESTAMP(3) WHERE task_id=? AND step_no=? AND ended_at IS NULL",state,summary,resource,card,t.id,n);
    event(t,"completed".equals(state)?"tool_completed":"tool_failed",n,name,state);
  }
  // Only the owning worker holds the immutable arguments. No body or credentials in the audit tables.
  void automatic(GenerationTask t,int n,Instant deadline){
    db.update("INSERT INTO agent_confirmation(id,task_id,step_no,status,expires_at,decided_at) VALUES(?,?,?,'automatic',?,CURRENT_TIMESTAMP(3))",
        UUID.randomUUID().toString(),t.id,n,Timestamp.from(deadline));
    Events.info("agent","automatic_decision","taskId",t.id,"step",n,"userId",t.userId);
  }
  void confirm(GenerationTask t,int n,String name,Map<String,Object> preview,Instant deadline) {
    var id=UUID.randomUUID().toString();
    var expiry=Instant.now().plusSeconds(180);
    if(expiry.isAfter(deadline))expiry=deadline;
    var p=new Pending(t,n,new Confirmation(id,expiry,Map.copyOf(preview)),new CompletableFuture<>());
    db.update("INSERT INTO agent_confirmation(id,task_id,step_no,status,expires_at) VALUES(?,?,?,'waiting',?)",id,t.id,n,Timestamp.from(expiry));
    db.update("UPDATE agent_tool_execution SET status='waiting' WHERE task_id=? AND step_no=?",t.id,n);
    pending.put(id,p);
    try {
      t.phase="confirming";
      event(t,"tool_confirmation_required",n,name,"waiting");
      while(!p.answer.isDone()){
        t.control.check();
        if(!Instant.now().isBefore(expiry))throw new ApiException(409,"AGENT_EXPIRED","确认超时，未执行操作");
        try{p.answer.get(250,TimeUnit.MILLISECONDS);}catch(TimeoutException ignored){}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new CancellationException();}
        catch(ExecutionException e){throw new IllegalStateException(e);}
      }
      var decision=p.answer.join();
      if(decision==Decision.CONFLICT)throw conflict();
      if(decision!=Decision.APPROVED)throw new ApiException(409,"AGENT_REJECTED","你已拒绝本次操作");
      if(!Instant.now().isBefore(expiry))throw new ApiException(409,"AGENT_EXPIRED","确认已过期");
      t.control.check();
      if(db.update("UPDATE agent_tool_execution SET status='running' WHERE task_id=? AND step_no=? AND status='waiting'",t.id,n)!=1)throw ApiException.invalid("任务已失效");
      event(t,"tool_progress",n,name,"running");
    } finally {
      pending.remove(id);
      db.update("UPDATE agent_confirmation SET status='expired' WHERE id=? AND status='waiting'",id);
    }
  }
  public void decide(long user,String taskId,String id,boolean approve){
    var p=pending.get(id);
    if(p==null||p.task.userId!=user||!p.task.id.equals(taskId))throw ApiException.missing();
    synchronized(p.task){
      if(p.answer.isDone())throw conflict();
      if(p.task.control.cancelled()||p.task.finalized.get())throw new ApiException(409,"AGENT_STOPPED","任务已结束，无法确认");
      var now=Instant.now();
      if(!now.isBefore(p.confirmation.expiresAt()))throw new ApiException(409,"AGENT_EXPIRED","确认超时，未执行操作");
      // Bind both sides of the deadline check through JDBC, even when the MySQL session uses another zone.
      var decidedAt=Timestamp.from(now);
      if(db.update("""
          UPDATE agent_confirmation SET status=?,decided_at=?
          WHERE id=? AND task_id=? AND step_no=? AND status='waiting' AND expires_at>?
          """,approve?"approved":"rejected",decidedAt,id,taskId,p.step,decidedAt)!=1){
        p.answer.complete(Decision.CONFLICT);
        throw conflict();
      }
      p.answer.complete(approve?Decision.APPROVED:Decision.REJECTED);
      Events.info("agent","decision","taskId",taskId,"userId",user,"step",p.step,"approved",approve);
    }
  }
  private JsonNode card(String value){
    if(value==null)return null;
    try{return json.readTree(value);}catch(com.fasterxml.jackson.core.JsonProcessingException ignored){return null;}
  }
  public List<Step> history(long user,String conversation){
    return db.query("""
        SELECT a.id,a.message_id,a.status AS task_status,s.*,c.id AS confirmation_id
        FROM agent_execution a JOIN agent_tool_execution s ON s.task_id=a.id
        LEFT JOIN agent_confirmation c ON c.task_id=s.task_id AND c.step_no=s.step_no AND c.status='waiting'
        WHERE a.user_id=? AND a.conversation_id=? ORDER BY a.started_at DESC,s.step_no DESC LIMIT 500
        """,(r,i)->{
      var p=pending.get(Objects.toString(r.getString("confirmation_id"),""));
      var end=r.getTimestamp("ended_at");
      return new Step(r.getString("task_id"),r.getString("message_id"),r.getString("task_status"),r.getInt("step_no"),r.getString("tool"),
          r.getString("status"),r.getString("summary"),r.getString("resource_id"),r.getTimestamp("started_at").toInstant(),end==null?null:end.toInstant(),
          p!=null&&p.task.userId==user&&!p.answer.isDone()&&Instant.now().isBefore(p.confirmation.expiresAt())?p.confirmation:null,card(r.getString("result_json")));
    },user,conversation);
  }
}
