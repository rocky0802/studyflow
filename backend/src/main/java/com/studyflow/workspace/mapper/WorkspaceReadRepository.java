package com.studyflow.workspace.mapper;

import com.studyflow.workspace.vo.WorkspaceViews.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class WorkspaceReadRepository {
  public record Profile(String nickname, String avatar, String zone, Integer targetMinutes) {}
  public record Interval(long start, long end) {}
  public record TaskCounts(long scheduledCompleted, long planned, long completed, long inProgress) {
    public int rate() { return planned==0 ? 0 : (int)Math.round(100.0*scheduledCompleted/planned); }
  }
  private final JdbcTemplate db;
  private final String eventWindow;

  public WorkspaceReadRepository(JdbcTemplate db) {
    this.db = db;
    boolean mysql = Boolean.TRUE.equals(db.execute((ConnectionCallback<Boolean>) connection ->
        "MySQL".equalsIgnoreCase(connection.getMetaData().getDatabaseProductName())));
    // Older tables and connection-cast note IDs can have different MySQL collations.
    // Normalize projections only, leaving indexed filters and joins untouched.
    String text = mysql ? "CONVERT(%s USING utf8mb4) COLLATE utf8mb4_unicode_ci" : "%s";
    String events = EVENTS.formatted(text.formatted("c.title"), text.formatted("c.id"),
        text.formatted("d.name"), text.formatted("d.id"), text.formatted("e.activity_type"),
        text.formatted("n.title"), text.formatted("CAST(n.id AS CHAR(24))"),
        text.formatted("a.original_filename"), text.formatted("a.id"), text.formatted("t.title"), text.formatted("t.id"));
    eventWindow = " FROM (" + events + ") activity_events WHERE "
        + "((epoch>=? AND epoch<?) OR (event_time>=? AND event_time<?))";
  }

  public Profile profile(long user) {
    return db.queryForObject("""
        SELECT u.username,u.avatar_url,p.timezone,COALESCE(p.daily_study_goal_minutes,60) FROM studyflow_users u
        LEFT JOIN studyflow_user_preferences p ON p.user_id=u.id WHERE u.id=?
        """, (r,n) -> new Profile(r.getString(1),r.getString(2),r.getString(3),
        r.getObject(4,Integer.class)),user);
  }

  public Documents documents(long user) {
    return db.queryForObject("""
        SELECT COUNT(*), COUNT(CASE WHEN parsed THEN 1 END), COUNT(CASE WHEN status='READY' THEN 1 END),
        COUNT(CASE WHEN status NOT IN ('PARSED','READY','FAILED') THEN 1 END),
        COUNT(CASE WHEN status='FAILED' THEN 1 END) FROM knowledge_document WHERE user_id=?
        """, (r,n) -> new Documents(r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4),r.getLong(5)),user);
  }

  public TaskCounts tasks(long user,long start,long end) {
    long[] scheduled = db.queryForObject("""
        SELECT COUNT(CASE WHEN status='COMPLETED' THEN 1 END), COUNT(*), COUNT(CASE WHEN status='IN_PROGRESS' THEN 1 END) FROM learning_todo
        WHERE user_id=? AND deleted=FALSE AND scheduled_at>=? AND scheduled_at<? AND status<>'CANCELLED'
        """,(r,n)->new long[]{r.getLong(1),r.getLong(2),r.getLong(3)},user,start,end);
    long completed = db.queryForObject("""
        SELECT COUNT(*) FROM learning_todo WHERE user_id=? AND deleted=FALSE AND status='COMPLETED'
        AND completed_at>=? AND completed_at<?
        """,Long.class,user,start,end);
    return new TaskCounts(scheduled[0],scheduled[1],completed,scheduled[2]);
  }

  public long completedTasks(long user) {
    return db.queryForObject("""
        SELECT COUNT(*) FROM learning_todo WHERE user_id=? AND deleted=FALSE AND status='COMPLETED'
        """, Long.class, user);
  }

  public long studySeconds(long user,long start,long end) {
    if(end<=start) return 0;
    return db.queryForObject("""
        SELECT COALESCE(SUM(LEAST(ended_at,?) - GREATEST(started_at,?)),0)
        FROM learning_interval WHERE user_id=? AND started_at<? AND ended_at>?
        """, Long.class, end,start,user,end,start)/1000;
  }

  public long taskStudyMinutes(long user,String task) {
    return db.queryForObject("SELECT COALESCE(SUM(ended_at-started_at),0) FROM learning_interval WHERE user_id=? AND todo_id=?",Long.class,user,task)/60_000;
  }

  public List<Interval> intervals(long user,long start,long end) {
    return db.query("""
        SELECT started_at,ended_at FROM learning_interval WHERE user_id=? AND started_at>=?
        AND started_at<? AND ended_at>?
        """,(r,n)->new Interval(r.getLong(1),r.getLong(2)),user,
        start == Long.MIN_VALUE ? start : start-45_000,end,start);
  }

  private static final String EVENTS = """
      SELECT 'CHAT' AS kind,%1$s AS title,m.created_at AS event_time,
        NULL AS epoch,%2$s AS source_id,NULL AS base_id FROM chat_conversations c JOIN chat_messages m
        ON m.conversation_id=c.id WHERE c.user_id=? AND LOWER(m.role)='user'
      UNION ALL SELECT 'DOCUMENT_UPLOAD',%3$s,d.created_at,NULL,%4$s,d.knowledge_base_id
        FROM knowledge_document d WHERE d.user_id=?
      UNION ALL SELECT %5$s,%3$s,NULL,e.occurred_at,%4$s,d.knowledge_base_id
        FROM learning_document_activity e JOIN knowledge_document d ON d.id=e.document_id AND d.user_id=e.user_id
        WHERE e.user_id=?
      UNION ALL SELECT 'NOTE_CREATE',%6$s,n.created_at,NULL,%7$s,NULL
        FROM studyflow_notes n WHERE n.user_id=? AND n.deleted_at IS NULL
      UNION ALL SELECT 'NOTE_EDIT',%6$s,n.updated_at,NULL,%7$s,NULL
        FROM studyflow_notes n WHERE n.user_id=? AND n.deleted_at IS NULL AND n.updated_at>n.created_at
      UNION ALL SELECT 'TRANSCRIPTION',%8$s,a.updated_at,NULL,%9$s,NULL
        FROM studyflow_attachments a WHERE a.user_id=? AND a.mime_type LIKE 'audio/%%' AND a.parse_status='READY'
      UNION ALL SELECT 'TASK_COMPLETE',%10$s,NULL,t.completed_at,%11$s,NULL
        FROM learning_todo t WHERE t.user_id=? AND t.deleted=FALSE AND t.status='COMPLETED'
      """;

  private List<Object> eventArgs(long user,long start,long end) {
    return new ArrayList<>(List.of(user,user,user,user,user,user,user,start,end,
        new java.sql.Timestamp(start),new java.sql.Timestamp(end)));
  }

  public void visitEvents(long user,long start,long end,java.util.function.BiConsumer<Instant,Boolean> visitor) {
    db.query("SELECT kind,event_time,epoch"+eventWindow, r -> {
      visitor.accept(eventTime(r),"TASK_COMPLETE".equals(r.getString("kind")));
    },eventArgs(user,start,end).toArray());
  }

  // Older heartbeats only affect streaks. Collapse them into quarter-hour buckets
  // (modern zone offsets are multiples of 15 minutes), retaining both ends at midnight.
  public void visitHistory(long user,long before,java.util.function.LongConsumer visitor) {
    db.query("""
        SELECT DISTINCT started_at-MOD(started_at,900000), ended_at-1-MOD(ended_at-1,900000)
        FROM learning_interval WHERE user_id=? AND ended_at<=?
        """,r -> {
      visitor.accept(r.getLong(1));
      visitor.accept(r.getLong(2));
    },user,before);
  }

  public List<Activity> activities(long user, long start, long end, int limit, int offset) {
    String query = "SELECT activity_events.*" + eventWindow
        + " ORDER BY COALESCE(epoch, UNIX_TIMESTAMP(event_time)*1000.0) DESC, event_time DESC, kind, source_id LIMIT ? OFFSET ?";
    var args = eventArgs(user,start,end);
    args.add(limit);
    args.add(offset);
    return db.query(query,(r,n)->activity(r),args.toArray());
  }

  private static Instant eventTime(ResultSet r) throws SQLException {
    Long epoch=r.getObject("epoch",Long.class);
    return epoch == null ? r.getTimestamp("event_time").toInstant()
        : Instant.ofEpochMilli(epoch);
  }

  private static Activity activity(ResultSet r) throws SQLException {
    String type=r.getString("kind"), id=r.getString("source_id");
    Instant time=eventTime(r);
    String path=switch(type) {
      case "CHAT" -> "/chat?conversation="+id.trim();
      case "NOTE_CREATE", "NOTE_EDIT" -> "/notes/"+id.trim();
      case "DOCUMENT_UPLOAD", "DOCUMENT_PARSED", "OCR_COMPLETE" -> "/knowledge/"+r.getString("base_id");
      case "TRANSCRIPTION" -> "/chat";
      default -> "/dashboard";
    };
    String summary=switch(type) {
      case "CHAT" -> "AI 学习对话";
      case "NOTE_CREATE" -> "创建学习笔记";
      case "NOTE_EDIT" -> "编辑学习笔记";
      case "DOCUMENT_UPLOAD" -> "上传知识库资料";
      case "DOCUMENT_PARSED" -> "知识库解析完成";
      case "OCR_COMPLETE" -> "知识库 OCR 识别完成";
      case "TRANSCRIPTION" -> "音频转录完成";
      default -> "完成学习待办";
    };
    return new Activity(type,r.getString("title"),summary,time,id.trim(),path);
  }

  public void recordDocument(String id,String version,long user,boolean ocr,Instant now) {
    db.update("""
        INSERT INTO learning_document_activity(document_id,version_id,user_id,activity_type,occurred_at)
        VALUES(?,?,?,?,?) ON DUPLICATE KEY UPDATE occurred_at=occurred_at
        """,id,version,user,ocr?"OCR_COMPLETE":"DOCUMENT_PARSED",now.toEpochMilli());
  }
}
