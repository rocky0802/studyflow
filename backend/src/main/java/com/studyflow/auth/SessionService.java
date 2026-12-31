package com.studyflow.auth;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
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
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {
  private static final SecureRandom RANDOM = new SecureRandom();
  private final JdbcTemplate jdbc;

  public SessionService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  public record SessionIdentity(long userId, String sessionId) {}
  public record SessionView(String id, String deviceName, String browser, String operatingSystem,
                            String deviceType, Instant createdAt, Instant lastActiveAt, boolean current) {}

  @Transactional
  public String issue(long userId, HttpServletRequest request, String deviceId) {
    byte[] bytes = new byte[32];
    RANDOM.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    String agent = limit(request.getHeader("User-Agent"), 512);
    String browser = browser(agent);
    String os = system(agent);
    lockUser(userId);
    String id=UUID.randomUUID().toString(), ip=limit(request.getRemoteAddr(),64);
    Timestamp expires=Timestamp.from(Instant.now().plus(7, ChronoUnit.DAYS));
    boolean reused=false;
    if (deviceId!=null) {
      reused=!jdbc.queryForList("SELECT id FROM studyflow_login_devices WHERE user_id=? AND device_id=? FOR UPDATE",
          String.class,userId,deviceId).isEmpty();
      if (!reused) jdbc.update("INSERT INTO studyflow_login_devices(id,user_id,device_id) VALUES(?,?,?)",
          UUID.randomUUID().toString(),userId,deviceId);
      jdbc.update("""
          UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
          WHERE user_id=? AND device_id=? AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP
          """,userId,deviceId);
    }
    jdbc.update("""
        INSERT INTO studyflow_user_sessions(id,user_id,token_hash,device_name,user_agent,ip_address,created_at,last_active_at,expires_at,device_id)
        VALUES(?,?,?,?,?,?,CURRENT_TIMESTAMP(3),CURRENT_TIMESTAMP(3),?,?)
        """,id,userId,hash(token),browser+" / "+os,agent,ip,expires,deviceId);
    Events.info("security","session_created","userId",userId,"deviceKnown",deviceId!=null,"reused",reused);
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
        SELECT * FROM (
          SELECT COALESCE(d.id,s.id) AS public_id,s.id,s.device_name,s.user_agent,s.created_at,s.last_active_at,
            ROW_NUMBER() OVER (PARTITION BY COALESCE(d.id,s.id)
              ORDER BY CASE WHEN s.id=? THEN 0 ELSE 1 END,s.created_at DESC,s.id) AS position_in_device
          FROM studyflow_user_sessions s
          LEFT JOIN studyflow_login_devices d ON d.user_id=s.user_id AND d.device_id=s.device_id
          WHERE s.user_id=? AND s.revoked_at IS NULL AND s.expires_at>CURRENT_TIMESTAMP
        ) active_devices
        WHERE position_in_device=1 ORDER BY last_active_at DESC,id
        """, (r, n) -> new SessionView(r.getString("public_id"), r.getString("device_name"),
        browser(r.getString("user_agent")), system(r.getString("user_agent")),deviceType(r.getString("user_agent")),
        r.getTimestamp("created_at").toInstant(), r.getTimestamp("last_active_at").toInstant(),
        current.sessionId().equals(r.getString("id"))), current.sessionId(),current.userId());
  }

  @Transactional
  public void revoke(SessionIdentity current, String id, boolean allowCurrent) {
    lockUser(current.userId());
    if (allowCurrent && !current.sessionId().equals(id)) throw ApiException.missing();
    if (!allowCurrent && !active(current)) throw unauthorized();
    if (id.startsWith("legacy:")) {
      if (!allowCurrent) throw ApiException.missing();
      jdbc.update("DELETE FROM studyflow_tokens WHERE token=? AND email=(SELECT email FROM studyflow_users WHERE id=?)",
          id.substring(7), current.userId());
      return;
    }
    String device=allowCurrent?null:jdbc.queryForList(
        "SELECT device_id FROM studyflow_login_devices WHERE user_id=? AND id=?",String.class,current.userId(),id)
        .stream().findFirst().orElse(null);
    boolean targetsCurrent=current.sessionId().equals(id)||device!=null&&Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM studyflow_user_sessions WHERE user_id=? AND id=? AND device_id=?)
        """,Boolean.class,current.userId(),current.sessionId(),device));
    if (!allowCurrent && targetsCurrent) throw ApiException.invalid("请通过退出登录结束当前会话");
    int count = device!=null?jdbc.update("""
        UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND device_id=? AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP
        """,current.userId(),device):jdbc.update("""
        UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND id=? AND (? OR device_id IS NULL) AND revoked_at IS NULL AND expires_at>CURRENT_TIMESTAMP
        """, current.userId(), id, allowCurrent);
    if (count == 0 && !allowCurrent) throw ApiException.missing();
    Events.info("security","session_revoked","userId",current.userId(),"count",count);
  }

  @Transactional
  public void revokeOthers(SessionIdentity session) {
    lockUser(session.userId());
    if (!active(session)) throw unauthorized();
    revokeExcept(session);
  }

  private void revokeExcept(SessionIdentity session) {
    int count=jdbc.update("""
        UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3)
        WHERE user_id=? AND id<>? AND revoked_at IS NULL
        """, session.userId(), session.sessionId());
    jdbc.update("DELETE FROM studyflow_tokens WHERE email=(SELECT email FROM studyflow_users WHERE id=?) AND token<>?",
        session.userId(), session.sessionId().startsWith("legacy:") ? session.sessionId().substring(7) : "");
    Events.info("security","sessions_revoked","userId",session.userId(),"count",count);
  }

  @Transactional
  public void revokeAll(long userId) {
    lockUser(userId);
    revokeExcept(new SessionIdentity(userId, ""));
  }

  private void lockUser(long userId) {
    jdbc.queryForObject("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",Long.class,userId);
  }

  public boolean active(SessionIdentity session) {
    if (session.sessionId().startsWith("legacy:")) return Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM studyflow_tokens t JOIN studyflow_users u ON u.email=t.email
          WHERE u.id=? AND t.token=? AND t.expires_at>CURRENT_TIMESTAMP
            AND u.status='ACTIVE' AND u.deleted_at IS NULL)
        """,Boolean.class,session.userId(),session.sessionId().substring(7)));
    return Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM studyflow_user_sessions s JOIN studyflow_users u ON u.id=s.user_id
          WHERE s.id=? AND s.user_id=? AND s.expires_at>CURRENT_TIMESTAMP AND s.revoked_at IS NULL
            AND u.status='ACTIVE' AND u.deleted_at IS NULL)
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

  private static String deviceType(String agent) {
    if(agent==null || agent.isBlank())return "未知设备";
    if(agent.contains("iPad") || agent.contains("Android")&&!agent.contains("Mobile"))return "平板";
    if(agent.contains("Mobile")||agent.contains("iPhone"))return "手机";
    return system(agent).equals("未知系统")?"未知设备":"电脑";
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
