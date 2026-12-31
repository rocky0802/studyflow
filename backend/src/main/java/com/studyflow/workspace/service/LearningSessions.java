package com.studyflow.workspace.service;
import com.studyflow.logging.Trace;

import com.studyflow.common.ApiException;
import com.studyflow.workspace.dto.WorkspaceRequests.Heartbeat;
import com.studyflow.workspace.vo.WorkspaceViews.Session;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningSessions {
  private static final long IDLE_MS = 45_000;
  private final JdbcTemplate db;
  private record State(String id,long start,long last,long sequence,Long end) {
    Session view() { return new Session(id,Instant.ofEpochMilli(start),
        end==null?null:Instant.ofEpochMilli(end),sequence); }
  }

  public LearningSessions(JdbcTemplate db) { this.db=db; }

  @Transactional
  public Session start(long user) {
    lockUser(db,user);
    long now=System.currentTimeMillis();
    db.update("UPDATE learning_session SET ended_at=last_heartbeat_at WHERE user_id=? AND ended_at IS NULL AND last_heartbeat_at<?",
        user,now-IDLE_MS);
    if (db.queryForObject("SELECT COUNT(*) FROM learning_session WHERE user_id=? AND ended_at IS NULL",Long.class,user)>0) {
      throw new ApiException(409,"LEARNING_SESSION_ACTIVE","另一个页面正在计时，请先结束该会话。");
    }
    String id=UUID.randomUUID().toString();
    db.update("INSERT INTO learning_session(id,user_id,started_at,last_heartbeat_at,heartbeat_sequence) VALUES(?,?,?,?,0)",id,user,now,now);
    return new State(id,now,now,0,null).view();
  }

  @Transactional
  public Session heartbeat(long user,String id,Heartbeat request) {
    State row=owned(user,id);
    if(row.end!=null || request.sequence()<=row.sequence) return row.view();
    long now=Math.max(row.last,System.currentTimeMillis());
    if(now-row.last>IDLE_MS) return close(user,row);
    if(request.active() && now>row.last) {
      String task=request.taskId();
      if(task!=null && db.queryForObject("SELECT COUNT(*) FROM learning_todo WHERE user_id=? AND id=? AND deleted=FALSE AND status='IN_PROGRESS' AND started_at<=?",Long.class,user,task,row.last)==0) task=null;
      db.update("INSERT INTO learning_interval(user_id,started_at,ended_at,todo_id) VALUES(?,?,?,?)",user,row.last,now,task);
    }
    db.update("UPDATE learning_session SET last_heartbeat_at=?,heartbeat_sequence=? WHERE user_id=? AND id=?",
        now,request.sequence(),user,id);
    return new State(id,row.start,now,request.sequence(),null).view();
  }

  @Transactional
  public Session finish(long user,String id) {
    State row=owned(user,id);
    return row.end==null?close(user,row):row.view();
  }

  @Scheduled(initialDelay=60_000,fixedDelay=60_000)
  public void expire() {
    Trace.independent(()->db.update("UPDATE learning_session SET ended_at=last_heartbeat_at WHERE ended_at IS NULL AND last_heartbeat_at<?",
        System.currentTimeMillis()-IDLE_MS)).run();
  }

  private Session close(long user,State row) {
    db.update("UPDATE learning_session SET ended_at=last_heartbeat_at WHERE user_id=? AND id=?",user,row.id);
    return new State(row.id,row.start,row.last,row.sequence,row.last).view();
  }

  private State owned(long user,String id) {
    return db.query("""
        SELECT id,started_at,last_heartbeat_at,heartbeat_sequence,ended_at FROM learning_session
        WHERE user_id=? AND id=? FOR UPDATE
        """,(r,n)->new State(r.getString(1),r.getLong(2),r.getLong(3),r.getLong(4),r.getObject(5,Long.class)),user,id)
        .stream().findFirst().orElseThrow(ApiException::missing);
  }

  static void lockUser(JdbcTemplate db,long user) {
    db.queryForObject("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",Long.class,user);
  }
}
