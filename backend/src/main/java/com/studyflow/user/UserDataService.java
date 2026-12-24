package com.studyflow.user;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.auth.AuthService;
import com.studyflow.auth.SessionService;
import com.studyflow.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class UserDataService {
  private static final Set<String> KINDS = Set.of("conversations", "knowledge", "notes", "recordings", "ocr", "tasks");
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final UserRepository users;
  private final UserProfileService profiles;
  private final AuthService auth;
  private final SessionService sessions;
  private final UserSecurityRecords security;

  public UserDataService(JdbcTemplate jdbc, ObjectMapper json, UserRepository users, UserProfileService profiles,
                         AuthService auth, SessionService sessions, UserSecurityRecords security) {
    this.jdbc = jdbc;
    this.json = json;
    this.users = users;
    this.profiles = profiles;
    this.auth = auth;
    this.sessions = sessions;
    this.security = security;
  }

  @Transactional
  public ExportJob export(long userId, List<String> types, String format) {
    if (types == null || types.isEmpty() || types.stream().anyMatch(type -> !KINDS.contains(type))) {
      throw ApiException.invalid("导出数据类型无效");
    }
    if (!Set.of("json", "markdown", "zip").contains(format)) throw ApiException.invalid("导出格式无效");
    try {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("profile", profiles.get(userId));
      payload.put("statistics", profiles.statistics(userId));
      if (types.contains("conversations")) {
        payload.put("conversations", jdbc.query("""
            SELECT id,title,model_config_id,pinned,created_at,updated_at
            FROM chat_conversations WHERE user_id=? ORDER BY created_at
            """, (row, n) -> Map.of("id", row.getString("id"), "title", row.getString("title"),
            "modelConfigId", Objects.requireNonNullElse(row.getString("model_config_id"), ""),
            "pinned", row.getBoolean("pinned"), "createdAt", row.getTimestamp("created_at").toInstant(),
            "updatedAt", row.getTimestamp("updated_at").toInstant()), userId));
      }
      payload.put("requestedTypes", types);
      payload.put("generatedAt", Instant.now());
      byte[] bytes = json.writerWithDefaultPrettyPrinter().writeValueAsBytes(payload);
      String id = UUID.randomUUID().toString();
      jdbc.update("INSERT INTO studyflow_user_exports(id,user_id,format,payload,expires_at) VALUES(?,?,?,?,?)",
          id, userId, "json", bytes, Timestamp.from(Instant.now().plus(Duration.ofHours(24))));
      return new ExportJob(id, "completed", "/api/users/me/data/exports/" + id + "/download", "导出任务已完成");
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw new ApiException(500, "EXPORT_FAILED", "个人数据导出失败，请稍后重试");
    }
  }

  public ExportJob status(long userId, String id) {
    return findExport(userId, id, false).map(row -> new ExportJob(row.id(), "completed",
        "/api/users/me/data/exports/" + row.id() + "/download", "导出任务已完成"))
        .orElseThrow(ApiException::missing);
  }

  public byte[] download(long userId, String id) {
    return findExport(userId, id, true).map(ExportRow::payload).orElseThrow(ApiException::missing);
  }

  @Transactional
  public void delete(long userId, String type) {
    if (!Set.of("conversations", "ocr", "recordings").contains(type)) {
      throw new ApiException(501, "DATA_KIND_UNAVAILABLE", "该类数据尚未接入清理接口");
    }
    if ("conversations".equals(type)) {
      jdbc.update("DELETE FROM chat_conversations WHERE user_id=? AND active_job_id IS NULL", userId);
      security.audit(userId, "CONVERSATIONS_DELETED");
      return;
    }
    throw new ApiException(501, "DATA_KIND_UNAVAILABLE", "该类数据尚未接入清理接口");
  }

  @Transactional
  public DeletionChallenge requestDeletion(SessionService.SessionIdentity session, String password) {
    UserAccount user = users.lock(session.userId());
    auth.verifyPassword(user, password);
    security.limit(user.id(), "ACCOUNT_DELETE", 3, Duration.ofHours(1));
    String id = UUID.randomUUID().toString();
    Instant expires = Instant.now().plus(Duration.ofMinutes(10));
    jdbc.update("""
        MERGE INTO studyflow_user_deletion_requests(user_id,id,session_id,expires_at,confirmed_at)
        KEY(user_id) VALUES(?,?,?,?,NULL)
        """, user.id(), id, session.sessionId(), Timestamp.from(expires));
    return new DeletionChallenge(id, expires);
  }

  @Transactional
  public void confirmDeletion(SessionService.SessionIdentity session, String id, String confirmation) {
    if (!"注销账号".equals(confirmation)) throw ApiException.invalid("请输入“注销账号”以确认");
    UserAccount user = users.lock(session.userId());
    Integer matches = jdbc.queryForObject("""
        SELECT COUNT(*) FROM studyflow_user_deletion_requests
        WHERE user_id=? AND id=? AND session_id=? AND expires_at>CURRENT_TIMESTAMP
        """, Integer.class, user.id(), id, session.sessionId());
    if (matches == null || matches != 1) throw ApiException.missing();
    sessions.revokeAll(user.id());
    jdbc.update("DELETE FROM studyflow_users WHERE id=?", user.id());
  }

  private Optional<ExportRow> findExport(long userId, String id, boolean includePayload) {
    String columns = includePayload ? "id,payload" : "id";
    return jdbc.query("SELECT " + columns + " FROM studyflow_user_exports WHERE user_id=? AND id=? AND expires_at>CURRENT_TIMESTAMP",
        (row, n) -> new ExportRow(row.getString("id"), includePayload ? row.getBytes("payload") : null), userId, id)
        .stream().findFirst();
  }

  private record ExportRow(String id, byte[] payload) {}
  public record ExportJob(String id, String status, String downloadUrl, String message) {}
  public record DeletionChallenge(String requestId, Instant expiresAt) {}
}
