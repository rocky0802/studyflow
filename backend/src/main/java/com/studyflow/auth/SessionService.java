package com.studyflow.auth;

import com.studyflow.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SessionService {
  private static final SecureRandom RANDOM = new SecureRandom();
  private final JdbcTemplate jdbc;

  public SessionService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  public record SessionIdentity(long userId, String sessionId) {}
  public record SessionView(String id, String deviceName, String browser, String operatingSystem,
                            Instant createdAt, Instant lastActiveAt, boolean current) {}

  public String issue(long userId, HttpServletRequest request) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    String agent = limit(request.getHeader("User-Agent"), 512);
    String browser = browser(agent);
    String os = system(agent);
    jdbc.update("""
        INSERT INTO studyflow_user_sessions(id,user_id,token_hash,device_name,user_agent,ip_address,created_at,last_active_at,expires_at)
        VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP(3),CURRENT_TIMESTAMP(3),?)
        """, UUID.randomUUID().toString(), userId, hash(token), browser + " / " + os, agent,
        limit(request.getRemoteAddr(), 64), Timestamp.from(Instant.now().plus(7, ChronoUnit.DAYS)));
    return token;
  }

  public SessionIdentity resolve(String bearer) {
    if (bearer == null || !(bearer.matches("[A-Za-z0-9_-]{43}") || bearer.matches("[a-fA-F0-9]{64}"))) throw unauthorized();
    String hash = hash(bearer);
    SessionIdentity found = jdbc.query("""
        SELECT s.user_id,s.id FROM studyflow_user_sessions s JOIN studyflow_users u ON u.id=s.user_id
        WHERE s.token_hash=? AND s.expires_at>CURRENT_TIMESTAMP AND s.revoked_at IS NULL
          AND u.status='ACTIVE' AND u.deleted_at IS NULL
        """, (row, n) -> new SessionIdentity(row.getLong(1), row.getString(2)), hash)
        .stream().findFirst().orElse(null);
    if (found != null) return found;
    boolean invalidated = Boolean.TRUE.equals(jdbc.queryForObject(
        "SELECT EXISTS(SELECT 1 FROM studyflow_user_sessions WHERE token_hash=?)", Boolean.class, hash));
    if (invalidated || bearer.length() != 64) throw unauthorized();
    return jdbc.query("""
        SELECT u.id,t.token FROM studyflow_tokens t JOIN studyflow_users u ON u.email=t.email
        WHERE t.token=? AND t.expires_at>CURRENT_TIMESTAMP AND u.status='ACTIVE' AND u.deleted_at IS NULL
        """, (row, n) -> new SessionIdentity(row.getLong(1), "legacy:" + row.getString(2)), bearer)
        .stream().findFirst().orElseThrow(SessionService::unauthorized);
  }

  /** Avoid writing on every chat polling request. */
  public void touch(SessionIdentity session) {
    jdbc.update("""
        UPDATE studyflow_user_sessions SET last_active_at=CURRENT_TIMESTAMP(3)
        WHERE id=? AND revoked_at IS NULL AND last_active_at<?
        """, session.sessionId(), Timestamp.from(Instant.now().minus(1, ChronoUnit.MINUTES)));
  }

  public List<SessionView> list(SessionIdentity current) {
    return jdbc.query("""
        SELECT id,device_name,user_agent,created_at,last_active_at FROM studyflow_user_sessions
        WHERE user_id=? AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP
        ORDER BY last_active_at DESC,id
        """, (r, n) -> new SessionView(r.getString("id"), r.getString("device_name"),
        browser(r.getString("user_agent")), system(r.getString("user_agent")),
        r.getTimestamp("created_at").toInstant(), r.getTimestamp("last_active_at").toInstant(),
        current.sessionId().equals(r.getString("id"))), current.userId());
  }

  public void revoke(SessionIdentity current, String id, boolean allowCurrent) {
    if (!allowCurrent && current.sessionId().equals(id)) throw ApiException.invalid("请通过退出登录结束当前会话");
    if (id.startsWith("legacy:")) {
      if (jdbc.update("DELETE FROM studyflow_tokens WHERE token=? AND email=(SELECT email FROM studyflow_users WHERE id=?)",
          id.substring(7), current.userId()) == 0 && !allowCurrent) throw ApiException.missing();
      return;
    }
    int count = jdbc.update("""
        UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND id=? AND revoked_at IS NULL
        """, current.userId(), id);
    if (count != 1 && !allowCurrent) throw ApiException.missing();
  }

  public void revokeOthers(SessionIdentity session) {
    jdbc.update("""
        UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND id<>? AND revoked_at IS NULL
        """, session.userId(), session.sessionId());
    jdbc.update("DELETE FROM studyflow_tokens WHERE email=(SELECT email FROM studyflow_users WHERE id=?) AND token<>?",
        session.userId(), session.sessionId().startsWith("legacy:") ? session.sessionId().substring(7) : "");
  }

  public void revokeAll(long userId) {
    revokeOthers(new SessionIdentity(userId, ""));
  }

  public boolean active(SessionIdentity session) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM studyflow_user_sessions
          WHERE id=? AND user_id=? AND expires_at>CURRENT_TIMESTAMP AND revoked_at IS NULL)
        """, Boolean.class, session.sessionId(), session.userId()));
  }

  static String deviceName(HttpServletRequest request) {
    String agent = limit(request.getHeader("User-Agent"), 512);
    return browser(agent) + " / " + system(agent);
  }

  public static ApiException unauthorized() { return new ApiException(401, "UNAUTHORIZED", "请重新登录"); }

  static String hash(String token) {
    try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII))); }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
  }

  private static String limit(String value, int max) {
    if (value == null) return "";
    int count = value.codePointCount(0, value.length());
    return value.substring(0, value.offsetByCodePoints(0, Math.min(max, count)));
  }

  private static String browser(String agent) {
    if (agent == null) return "未知浏览器";
    if (agent.contains("Edg/") || agent.contains("EdgA/") || agent.contains("EdgiOS/")) return "Edge";
    if (agent.contains("Firefox/") || agent.contains("FxiOS/")) return "Firefox";
    if (agent.contains("Chrome/") || agent.contains("CriOS/")) return "Chrome";
    if (agent.contains("Safari/")) return "Safari";
    return "未知浏览器";
  }

  private static String system(String agent) {
    if (agent == null) return "未知系统";
    if (agent.contains("iPhone") || agent.contains("iPad")) return "iOS";
    if (agent.contains("Android")) return "Android";
    if (agent.contains("Windows")) return "Windows";
    if (agent.contains("Macintosh")) return "macOS";
    if (agent.contains("Linux")) return "Linux";
    return "未知系统";
  }
}
