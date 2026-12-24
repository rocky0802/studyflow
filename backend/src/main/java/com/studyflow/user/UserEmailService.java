package com.studyflow.user;

import com.studyflow.auth.AuthService;
import com.studyflow.auth.SessionService;
import com.studyflow.auth.SessionService.SessionIdentity;
import com.studyflow.common.ApiException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class UserEmailService {
  private static final SecureRandom RANDOM = new SecureRandom();
  private final JdbcTemplate jdbc;
  private final UserRepository users;
  private final UserSecurityRecords security;
  private final SessionService sessions;
  private final AuthService auth;
  private final PasswordEncoder encoder;
  private final TransactionTemplate transactions;
  private final ObjectProvider<JavaMailSender> mail;
  private final String sender;
  private final String host;

  public UserEmailService(JdbcTemplate jdbc, UserRepository users, UserSecurityRecords security, SessionService sessions,
      AuthService auth, PasswordEncoder encoder, PlatformTransactionManager transactions, ObjectProvider<JavaMailSender> mail,
      @Value("${studyflow.profile.mail-from:}") String sender, @Value("${spring.mail.host:}") String host) {
    this.jdbc = jdbc;
    this.users = users;
    this.security = security;
    this.sessions = sessions;
    this.auth = auth;
    this.encoder = encoder;
    this.transactions = new TransactionTemplate(transactions);
    this.mail = mail;
    this.sender = sender;
    this.host = host;
  }

  public Challenge issue(SessionIdentity session, Purpose purpose, String newEmail, String password) {
    JavaMailSender client = mail.getIfAvailable();
    if (client == null || sender.isBlank() || host.isBlank()) {
      throw new ApiException(503, "EMAIL_DELIVERY_UNCONFIGURED", "邮件服务尚未配置，请联系管理员");
    }
    security.limit(session.userId(), "EMAIL_SEND_BURST", 1, Duration.ofMinutes(1));
    security.limit(session.userId(), "EMAIL_SEND", 5, Duration.ofHours(1));
    String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
    var challenge = new Challenge(UUID.randomUUID().toString(), Instant.now().plus(Duration.ofMinutes(10)));
    String destination = transactions.execute(status -> {
      UserAccount user = lock(session);
      String email = user.email();
      if (purpose == Purpose.CHANGE) {
        auth.verifyPassword(user, password);
        email = newEmail.strip().toLowerCase(Locale.ROOT);
        if (email.equalsIgnoreCase(user.email())) throw ApiException.invalid("新邮箱必须与当前邮箱不同");
        if (users.emailExists(email)) throw emailConflict();
      } else if (user.emailVerified()) {
        throw new ApiException(409, "EMAIL_ALREADY_VERIFIED", "当前邮箱已验证");
      }
      jdbc.update("DELETE FROM studyflow_user_email_challenges WHERE user_id=? AND purpose=?", user.id(), purpose.name());
      jdbc.update("""
          INSERT INTO studyflow_user_email_challenges(id,user_id,session_id,purpose,email,code_hash,expires_at)
          VALUES(?,?,?,?,?,?,?)
          """, challenge.requestId(), user.id(), session.sessionId(), purpose.name(), email, encoder.encode(code),
          Timestamp.from(challenge.expiresAt()));
      return email;
    });
    try {
      var message = new SimpleMailMessage();
      message.setFrom(sender);
      message.setTo(destination);
      message.setSubject("StudyFlow 邮箱验证码");
      message.setText("你的验证码为 " + code + "，10 分钟内有效。若你没有发起此操作，可忽略本邮件。");
      client.send(message);
    } catch (MailException failure) {
      remove(session.userId(), challenge.requestId());
      throw new ApiException(503, "EMAIL_DELIVERY_FAILED", "验证邮件暂时无法发送，请稍后重试");
    }
    security.audit(session.userId(), "EMAIL_CODE_SENT");
    return challenge;
  }

  /** Compatibility facade used by the existing profile controller. */
  public Challenge request(long userId, SessionIdentity session, String newEmail, String password) {
    if (userId != session.userId()) throw SessionService.unauthorized();
    return issue(session, Purpose.CHANGE, newEmail, password);
  }

  /** Compatibility facade used by the existing profile controller. */
  public UserProfileView confirm(long userId, SessionIdentity session, String requestId, String code) {
    if (userId != session.userId()) throw SessionService.unauthorized();
    return confirm(session, Purpose.CHANGE, requestId, code);
  }

  @Transactional(noRollbackFor = ApiException.class)
  public UserProfileView confirm(SessionIdentity session, Purpose purpose, String id, String code) {
    UserAccount user = lock(session);
    var challenge = jdbc.query("""
        SELECT email,code_hash,expires_at,attempts FROM studyflow_user_email_challenges
        WHERE id=? AND user_id=? AND session_id=? AND purpose=? FOR UPDATE
        """, (rs, row) -> new StoredChallenge(rs.getString(1), rs.getString(2),
        rs.getTimestamp(3).toInstant(), rs.getInt(4)), id, user.id(), session.sessionId(), purpose.name())
        .stream().findFirst().orElseThrow(ApiException::missing);
    if (!challenge.expiresAt().isAfter(Instant.now())) {
      remove(user.id(), id);
      throw new ApiException(410, "EMAIL_CODE_EXPIRED", "验证码已过期，请重新申请");
    }
    if (!encoder.matches(code, challenge.hash())) {
      if (challenge.attempts() >= 4) {
        remove(user.id(), id);
        throw new ApiException(429, "EMAIL_CODE_EXHAUSTED", "验证失败次数过多，请重新申请");
      }
      jdbc.update("UPDATE studyflow_user_email_challenges SET attempts=attempts+1 WHERE id=? AND user_id=?", id, user.id());
      throw ApiException.invalid("验证码不正确");
    }
    if (purpose == Purpose.CHANGE) {
      if (users.emailExists(challenge.email())) throw emailConflict();
      sessions.revokeAll(user.id());
    } else if (!user.email().equals(challenge.email())) {
      throw ApiException.invalid("登录邮箱已变更，请重新申请验证码");
    }
    users.verifyEmail(user.id(), challenge.email());
    remove(user.id(), id);
    security.audit(user.id(), purpose == Purpose.CHANGE ? "EMAIL_CHANGED" : "EMAIL_VERIFIED");
    return UserProfileView.from(users.require(user.id()));
  }

  private UserAccount lock(SessionIdentity session) {
    UserAccount user = users.lock(session.userId());
    if (!sessions.active(session)) throw SessionService.unauthorized();
    return user;
  }

  private void remove(long userId, String id) {
    jdbc.update("DELETE FROM studyflow_user_email_challenges WHERE user_id=? AND id=?", userId, id);
  }

  private ApiException emailConflict() { return new ApiException(409, "EMAIL_ALREADY_REGISTERED", "该邮箱已注册"); }

  public enum Purpose { VERIFY, CHANGE }
  public record Challenge(String requestId, Instant expiresAt) {}
  private record StoredChallenge(String email, String hash, Instant expiresAt, int attempts) {}
}
