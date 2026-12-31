package com.studyflow.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.auth.AuthService;
import com.studyflow.auth.SessionService;
import com.studyflow.bot.QqBindingService;
import com.studyflow.chat.service.ChatService;
import com.studyflow.common.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class UserDataService {
  private static final Logger log = LoggerFactory.getLogger(UserDataService.class);
  private static final Set<String> KINDS = Set.of("conversations", "knowledge", "notes", "tasks");
  private static final int EXPORT_ROWS = 100;
  private static final int SECTION_BYTES = 400_000;
  private static final int DELETE_LIMIT = 100;
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final ChatService chats;
  private final UserSecurityRecords security;
  private final UserRepository users;
  private final AuthService auth;
  private final SessionService sessions;
  private final QqBindingService bindings;

  public UserDataService(JdbcTemplate jdbc, ObjectMapper json, ChatService chats, UserSecurityRecords security,
                         UserRepository users, AuthService auth, SessionService sessions, QqBindingService bindings) {
    this.jdbc = jdbc;
    this.json = json;
    this.chats = chats;
    this.security = security;
    this.users = users;
    this.auth = auth;
    this.sessions = sessions;
    this.bindings = bindings;
  }

  @Transactional
  public ExportJob export(long userId, List<String> types, String format) {
    if (types == null || types.isEmpty() || types.size() > KINDS.size()
        || types.stream().anyMatch(type -> type == null || !KINDS.contains(type))) {
      throw ApiException.invalid("导出数据类型无效");
    }
    if (!"json".equals(format)) throw ApiException.invalid("目前仅支持 JSON 导出");
    security.limit(userId, "DATA_EXPORT", 5, Duration.ofHours(1));
    try {
      Map<String, Object> payload = new LinkedHashMap<>();
      List<String> truncated = new ArrayList<>();
      payload.put("version", 1);
      payload.put("requestedTypes", types.stream().distinct().toList());
      payload.put("generatedAt", Instant.now());
      if (types.contains("conversations")) {
        section(payload, truncated, "conversations", """
            SELECT id,title,pinned,created_at,updated_at FROM chat_conversations
            WHERE user_id=? ORDER BY updated_at DESC,id DESC LIMIT ?
            """, userId, EXPORT_ROWS + 1);
        section(payload, truncated, "messages", """
            SELECT m.id,m.conversation_id,m.parent_message_id,m.role,m.status,m.created_at,
                   LEFT(m.content,8000) AS content,CHAR_LENGTH(m.content)>8000 AS content_truncated
            FROM chat_messages m JOIN
              (SELECT id FROM chat_conversations WHERE user_id=? ORDER BY updated_at DESC,id DESC LIMIT ?) c
            ON c.id=m.conversation_id WHERE m.role IN ('user','assistant')
            ORDER BY m.created_at DESC,m.id DESC LIMIT ?
            """, userId, EXPORT_ROWS, EXPORT_ROWS + 1);
      }
      if (types.contains("notes")) {
        section(payload, truncated, "notes", """
            SELECT id,title,content_format,LEFT(content,8000) AS content,
                   CHAR_LENGTH(content)>8000 AS content_truncated,summary,created_at,updated_at
            FROM studyflow_notes WHERE user_id=? AND deleted_at IS NULL
            ORDER BY updated_at DESC,id DESC LIMIT ?
            """, userId, EXPORT_ROWS + 1);
      }
      if (types.contains("knowledge")) {
        section(payload, truncated, "knowledgeBases", """
            SELECT id,name,description,category,created_at,updated_at FROM knowledge_base WHERE user_id=?
            ORDER BY updated_at DESC,id DESC LIMIT ?
            """, userId, EXPORT_ROWS + 1);
        section(payload, truncated, "knowledgeDocuments", """
            SELECT d.id,d.knowledge_base_id,d.name,d.source_type,d.file_type,d.file_size,d.status,d.created_at,d.updated_at,
                   LEFT(d.extracted_text,8000) AS content,CHAR_LENGTH(d.extracted_text)>8000 AS content_truncated
            FROM knowledge_document d JOIN knowledge_base k ON k.id=d.knowledge_base_id AND k.user_id=d.user_id
            WHERE d.user_id=? ORDER BY d.updated_at DESC,d.id DESC LIMIT ?
            """, userId, EXPORT_ROWS + 1);
      }
      if (types.contains("tasks")) {
        section(payload, truncated, "scheduledTasks", """
            SELECT id,name,description,task_type,schedule_type,timezone,enabled,schedule_status,
                   next_run_at,last_run_at,last_run_status,created_at,updated_at
            FROM studyflow_scheduled_tasks WHERE user_id=? AND deleted_at IS NULL ORDER BY updated_at DESC,id DESC LIMIT ?
            """, userId, EXPORT_ROWS + 1);
      }
      payload.put("truncatedSections", truncated);
      byte[] bytes = json.writeValueAsBytes(payload);
      String id = UUID.randomUUID().toString();
      jdbc.update("INSERT INTO studyflow_user_exports(id,user_id,format,payload,expires_at) VALUES(?,?,?,?,?)",
          id, userId, "json", bytes, Timestamp.from(Instant.now().plus(Duration.ofHours(24))));
      security.audit(userId, "DATA_EXPORTED");
      return completed(id, !truncated.isEmpty());
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      log.warn("Personal export failed userId={} type={}", userId, e.getClass().getSimpleName());
      throw new ApiException(500, "EXPORT_FAILED", "个人数据导出失败，请稍后重试");
    }
  }

  private void section(Map<String, Object> payload, List<String> truncated, String key, String sql, Object... args)
      throws com.fasterxml.jackson.core.JsonProcessingException {
    var rows = jdbc.queryForList(sql, args);
    List<Map<String, Object>> accepted = new ArrayList<>();
    boolean clipped = false;
    int bytes = 0;
    for (var row : rows) {
      bytes += json.writeValueAsBytes(row).length + 1;
      if (accepted.size() >= EXPORT_ROWS || bytes > SECTION_BYTES) { clipped = true; break; }
      Object marker = row.get("content_truncated");
      clipped |= Boolean.TRUE.equals(marker) || marker instanceof Number n && n.intValue() != 0;
      accepted.add(row);
    }
    if (clipped) truncated.add(key);
    payload.put(key, accepted);
  }

  private ExportJob completed(String id, boolean truncated) {
    return new ExportJob(id, "completed", "/api/users/me/data/export/" + id + "/download",
        truncated ? "导出完成，部分数据因大小限制已截断（详见 JSON）" : "导出任务已完成，下载有效期为 24 小时");
  }

  public ExportJob status(long userId, String id) {
    return findExport(userId, id, false).map(row -> new ExportJob(row.id(), "completed",
        "/api/users/me/data/export/" + row.id() + "/download", "导出可下载；请查看 JSON 中的 truncatedSections"))
        .orElseThrow(ApiException::missing);
  }

  public byte[] download(long userId, String id) {
    return findExport(userId, id, true).map(ExportRow::payload).orElseThrow(ApiException::missing);
  }

  public DeleteResult delete(long userId, String type, String scope, String confirmation) {
    if (!"conversations".equals(type)) {
      throw new ApiException(501, "DATA_KIND_UNAVAILABLE", "该类数据尚未接入清理接口");
    }
    if (!"all".equals(scope) || !"DELETE_CONVERSATIONS".equals(confirmation)) {
      throw ApiException.invalid("请确认清理当前账号的全部 AI 对话");
    }
    var ids = jdbc.queryForList("""
        SELECT id FROM chat_conversations WHERE user_id=? AND active_job_id IS NULL
        ORDER BY id LIMIT ?
        """, String.class, userId, DELETE_LIMIT);
    int deleted = 0, skipped = 0, failed = 0;
    for (String id : ids) {
      try {
        chats.delete(userId, id);
        deleted++;
      } catch (ApiException e) {
        if (e.status() == 409) skipped++;
        else if (e.status() != 404) failed++;
      } catch (RuntimeException e) {
        failed++;
        log.warn("Conversation cleanup failed userId={} conversationId={} type={}", userId, id, e.getClass().getSimpleName());
      }
    }
    long remaining = jdbc.queryForObject("SELECT COUNT(*) FROM chat_conversations WHERE user_id=?", Long.class, userId);
    long active = jdbc.queryForObject("""
        SELECT COUNT(*) FROM chat_conversations WHERE user_id=? AND active_job_id IS NOT NULL
        """, Long.class, userId);
    if (deleted > 0) security.audit(userId, "CONVERSATIONS_DELETED");
    return new DeleteResult(deleted, Math.max(skipped, active), failed, remaining);
  }

  @Transactional
  public DeletionChallenge requestDeletion(SessionService.SessionIdentity session, String password) {
    long userId = session.userId();
    security.limit(userId, "DELETION_REQUEST", 5, Duration.ofMinutes(15));
    var user = users.lock(userId);
    if (session.sessionId().startsWith("legacy:") || !sessions.active(session)) throw SessionService.unauthorized();
    auth.verifyPassword(user, password);
    var challenge = new DeletionChallenge(UUID.randomUUID().toString(), Instant.now().plus(Duration.ofMinutes(5)));
    jdbc.update("DELETE FROM studyflow_user_deletion_requests WHERE user_id=?", userId);
    jdbc.update("INSERT INTO studyflow_user_deletion_requests(user_id,id,session_id,expires_at) VALUES(?,?,?,?)",
        userId, challenge.requestId(), session.sessionId(), Timestamp.from(challenge.expiresAt()));
    security.audit(userId, "DELETION_REQUESTED");
    return challenge;
  }

  @Transactional
  public void confirmDeletion(SessionService.SessionIdentity session, String id, String confirmation) {
    if (!"注销账号".equals(confirmation)) throw ApiException.invalid("请输入“注销账号”以确认");
    long userId = session.userId();
    users.lock(userId);
    if (!sessions.active(session)) throw SessionService.unauthorized();
    if (jdbc.update("""
        UPDATE studyflow_user_deletion_requests SET confirmed_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND id=? AND session_id=? AND confirmed_at IS NULL AND expires_at>?
        """, userId, id, session.sessionId(), Timestamp.from(Instant.now())) != 1) {
      throw ApiException.invalid("申请已失效，请重新验证密码");
    }
    if (!jdbc.queryForList("SELECT id FROM studyflow_bots WHERE user_id=? AND deleted_at IS NULL AND desired_state='RUNNING' FOR UPDATE", userId).isEmpty()) {
      throw new ApiException(409, "BOT_RUNNING", "请先停止正在运行的 QQ 机器人");
    }
    jdbc.update("""
        UPDATE studyflow_scheduled_tasks SET enabled=FALSE,schedule_status='PAUSED',next_run_at=NULL
        WHERE user_id=? AND deleted_at IS NULL AND enabled=TRUE AND claim_id IS NULL
        """, userId);
    jdbc.update("DELETE FROM studyflow_user_bindings WHERE user_id=? AND platform='qq'", userId);
    jdbc.update("UPDATE studyflow_user_preferences SET qq_notification=FALSE WHERE user_id=?", userId);
    jdbc.update("DELETE FROM studyflow_user_email_challenges WHERE user_id=?", userId);
    if (!jdbc.queryForList("SELECT id FROM studyflow_scheduled_tasks WHERE user_id=? AND claim_id IS NOT NULL FOR UPDATE", userId).isEmpty()) {
      throw new ApiException(409, "TASK_RUNNING", "定时任务正在执行，请稍后重试");
    }
    sessions.revokeAll(userId);
    users.markDeletionPending(userId);
    security.audit(userId, "DELETION_CONFIRMED");
    bindings.revoke(userId);
  }

  private Optional<ExportRow> findExport(long userId, String id, boolean includePayload) {
    String columns = includePayload ? "id,payload" : "id";
    return jdbc.query("SELECT " + columns + " FROM studyflow_user_exports WHERE user_id=? AND id=? AND expires_at>CURRENT_TIMESTAMP",
        (row, n) -> new ExportRow(row.getString("id"), includePayload ? row.getBytes("payload") : null), userId, id)
        .stream().findFirst();
  }

  private record ExportRow(String id, byte[] payload) {}
  public record ExportJob(String id, String status, String downloadUrl, String message) {}
  public record DeleteResult(int deleted, long skippedActive, int failed, long remaining) {}
  public record DeletionChallenge(String requestId, Instant expiresAt) {}
}
