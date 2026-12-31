package com.studyflow.user;

import com.studyflow.common.ApiException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserSecurityRecords {
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher publisher;
  private final JdbcTemplate jdbc;
  private final UserRepository users;

  public UserSecurityRecords(JdbcTemplate jdbc, UserRepository users) {
    this.jdbc = jdbc;
    this.users = users;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void limit(long userId, String action, int maximum, Duration duration) {
    users.lock(userId);
    Instant now = Instant.now();
    var window = jdbc.query("""
        SELECT attempts,window_until FROM studyflow_user_security_limits WHERE user_id=? AND action=?
        """, (row, n) -> new Window(row.getInt(1), row.getTimestamp(2).toInstant()), userId, action)
        .stream().findFirst();
    if (window.isEmpty()) {
      jdbc.update("INSERT INTO studyflow_user_security_limits VALUES (?,?,?,1)", userId, action, Timestamp.from(now.plus(duration)));
    } else if (!window.get().until().isAfter(now)) {
      jdbc.update("UPDATE studyflow_user_security_limits SET attempts=1,window_until=? WHERE user_id=? AND action=?",
          Timestamp.from(now.plus(duration)), userId, action);
    } else {
      if (window.get().attempts() >= maximum) throw new ApiException(429, "RATE_LIMITED", "操作过于频繁，请稍后再试");
      jdbc.update("UPDATE studyflow_user_security_limits SET attempts=attempts+1 WHERE user_id=? AND action=?", userId, action);
    }
  }

  public void audit(long userId, String event) {
    record(userId, event, null, null);
    if(java.util.Set.of("PASSWORD_CHANGED","EMAIL_CHANGED","EMAIL_VERIFIED","QQ_UNBOUND").contains(event))
      publisher.publishEvent(new com.studyflow.notification.event.Notice(userId,
          com.studyflow.notification.event.NoticeKind.valueOf(event),null,UUID.randomUUID().toString()));
  }

  public void login(long userId, boolean success, String device, String address) {
    String masked = address != null && address.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")
        ? address.substring(0, address.lastIndexOf('.') + 1) + "*" : "已隐藏";
    record(userId, success ? "LOGIN_SUCCESS" : "LOGIN_FAILED", device, masked);
  }

  private void record(long userId, String event, String device, String maskedIp) {
    jdbc.update("INSERT INTO studyflow_user_security_events(id,user_id,event_type,device_name,masked_ip) VALUES(?,?,?,?,?)",
        UUID.randomUUID().toString(), userId, event, device, maskedIp);
  }

  public LoginHistory history(long userId, int page, int size) {
    if (page < 1 || page > 10000 || size < 1 || size > 100) throw ApiException.invalid("分页参数无效");
    long count = jdbc.queryForObject("""
        SELECT COUNT(*) FROM studyflow_user_security_events WHERE user_id=? AND event_type IN ('LOGIN_SUCCESS','LOGIN_FAILED')
        """, Long.class, userId);
    var items = jdbc.query("""
        SELECT id,created_at,device_name,event_type,masked_ip FROM studyflow_user_security_events
        WHERE user_id=? AND event_type IN ('LOGIN_SUCCESS','LOGIN_FAILED')
        ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?
        """, (row, n) -> new LoginRecord(row.getString("id"), row.getTimestamp("created_at").toInstant(),
        row.getString("device_name"), row.getString("event_type").equals("LOGIN_SUCCESS"),
        row.getString("masked_ip")), userId, size, (page - 1) * size);
    return new LoginHistory(items, count);
  }

  private record Window(int attempts, Instant until) {}
  public record LoginRecord(String id, Instant loginAt, String deviceName, boolean success, String maskedIp) {}
  public record LoginHistory(List<LoginRecord> items, long total) {}
}
