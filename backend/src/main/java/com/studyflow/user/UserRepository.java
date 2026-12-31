package com.studyflow.user;

import com.studyflow.common.ApiException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {
  private final JdbcTemplate jdbc;
  private static final String COLUMNS = """
      id,username,email,password_hash,avatar_url,bio,email_verified,role,status,created_at,updated_at,last_login_at
      """;

  public UserRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  public Optional<UserAccount> byEmail(String email) {
    return jdbc.query("SELECT " + COLUMNS + " FROM studyflow_users WHERE email=?", this::row, email)
        .stream().findFirst();
  }

  public Optional<UserAccount> lockVerified(String email) {
    return jdbc.query("SELECT " + COLUMNS + " FROM studyflow_users WHERE email=? AND email_verified=TRUE AND status='ACTIVE' FOR UPDATE",
        this::row, email).stream().filter(user -> user.email().equalsIgnoreCase(email)).findFirst();
  }

  public Optional<UserAccount> byId(long id) { return byId(id, false); }

  public UserAccount require(long id) { return active(byId(id)); }

  public UserAccount lock(long id) { return active(byId(id, true)); }

  private Optional<UserAccount> byId(long id, boolean lock) {
    return jdbc.query("SELECT " + COLUMNS + " FROM studyflow_users WHERE id=?" + (lock ? " FOR UPDATE" : ""),
        this::row, id).stream().findFirst();
  }

  private UserAccount active(Optional<UserAccount> user) {
    return user.filter(UserAccount::active).orElseThrow(() -> new ApiException(401, "UNAUTHORIZED", "请重新登录"));
  }

  public void claimId(long id) { jdbc.update("INSERT INTO studyflow_user_id_registry(user_id) VALUES(?)", id); }

  public void create(long id, String name, String email, String hash) {
    jdbc.update("INSERT INTO studyflow_users(id,username,email,password_hash) VALUES(?,?,?,?)", id, name, email, hash);
  }

  public boolean emailExists(String email) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
        "SELECT EXISTS (SELECT 1 FROM studyflow_users WHERE email=?)", Boolean.class, email));
  }

  public boolean idExists(long id) {
    return Boolean.TRUE.equals(jdbc.queryForObject(
        "SELECT EXISTS (SELECT 1 FROM studyflow_users WHERE id=?)", Boolean.class, id));
  }

  public void markLogin(long id) {
    jdbc.update("UPDATE studyflow_users SET last_login_at=CURRENT_TIMESTAMP(3) WHERE id=?", id);
  }

  public void updateProfile(long id, String name, String bio) {
    jdbc.update("UPDATE studyflow_users SET username=?,bio=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", name, bio, id);
  }

  public void setAvatar(long id, String key) {
    jdbc.update("UPDATE studyflow_users SET avatar_url=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", key, id);
  }

  public boolean hasAvatar(long id, String key) {
    return Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS (SELECT 1 FROM studyflow_users WHERE id=? AND avatar_url=? AND status='ACTIVE')
        """, Boolean.class, id, key));
  }

  public OptionalLong ownerByAvatar(String key) {
    return jdbc.query("SELECT id FROM studyflow_users WHERE avatar_url=? AND status='ACTIVE'", (r, n) -> r.getLong(1), key)
        .stream().mapToLong(Long::longValue).findFirst();
  }

  public void changePassword(long id, String hash) {
    jdbc.update("UPDATE studyflow_users SET password_hash=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", hash, id);
    clearReset(id);
  }

  public void verifyEmail(long id, String email) {
    jdbc.update("UPDATE studyflow_users SET email=?,email_verified=TRUE,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", email, id);
    clearReset(id);
  }

  private void clearReset(long id) {
    jdbc.update("DELETE FROM studyflow_user_email_challenges WHERE user_id=? AND purpose='RESET'", id);
  }

  public void markDeletionPending(long id) {
    jdbc.update("UPDATE studyflow_users SET status='DELETION_PENDING',updated_at=CURRENT_TIMESTAMP(3) WHERE id=?", id);
  }

  public void changeEmail(long id, String email) {
    verifyEmail(id, email);
  }

  private UserAccount row(ResultSet result, int ignored) throws SQLException {
    return new UserAccount(result.getLong("id"), result.getString("username"), result.getString("email"),
        result.getString("password_hash"), result.getString("avatar_url"), result.getString("bio"),
        result.getBoolean("email_verified"), result.getString("role"), result.getString("status"),
        timestamp(result, "created_at"), timestamp(result, "updated_at"), timestamp(result, "last_login_at"));
  }

  static Instant timestamp(ResultSet result, String column) throws SQLException {
    var value = result.getTimestamp(column);
    return value == null ? null : value.toInstant();
  }
}
