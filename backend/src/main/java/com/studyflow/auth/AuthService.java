package com.studyflow.auth;

import com.studyflow.common.ApiException;
import com.studyflow.user.UserAccount;
import com.studyflow.user.UserProfileView;
import com.studyflow.user.UserRepository;
import com.studyflow.user.UserSecurityRecords;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {
  private static final int MAX_ID_ATTEMPTS = 10;
  private final UserRepository users;
  private final SessionService sessions;
  private final UserIdGenerator ids;
  private final UserSecurityRecords security;
  private final TransactionTemplate insertAttempt;
  private final PasswordEncoder passwords;
  private final String dummyPasswordHash;

  public AuthService(UserRepository users, SessionService sessions, PlatformTransactionManager transactions, UserIdGenerator ids,
                     UserSecurityRecords security, PasswordEncoder passwords) {
    this.users = users;
    this.sessions = sessions;
    this.ids = ids;
    this.security = security;
    this.passwords = passwords;
    this.dummyPasswordHash = passwords.encode("studyflow-unused-account");
    insertAttempt = new TransactionTemplate(transactions);
    insertAttempt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public UserProfileView register(String rawName, String rawEmail, String password) {
    String name = AccountValidation.username(rawName);
    String email = normalizeEmail(rawEmail);
    AccountValidation.newPassword(password);
    String hash = passwords.encode(password);
    for (int i = 0; i < MAX_ID_ATTEMPTS; i++) {
      long id = ids.nextId();
      if (id < UserIdGenerator.MIN_ID || id > UserIdGenerator.MAX_ID) throw new IllegalStateException("Invalid UserIdGenerator output");
      try {
        insertAttempt.executeWithoutResult(status -> {
          users.create(id, name, email, hash);
          users.claimId(id);
        });
        return UserProfileView.from(users.require(id));
      } catch (DuplicateKeyException conflict) {
        if (users.emailExists(email)) throw emailConflict();
        if (!users.idExists(id)) throw conflict;
      }
    }
    throw new ApiException(503, "USER_ID_UNAVAILABLE", "暂时无法分配用户 ID，请稍后重新注册");
  }

  @Transactional(noRollbackFor = ApiException.class)
  public LoginView login(String email, String password, HttpServletRequest request, String deviceId) {
    String normalizedEmail = normalizeEmail(email);
    UserAccount candidate = users.byEmail(normalizedEmail).orElse(null);
    String hash = candidate == null || candidate.passwordHash() == null ? dummyPasswordHash : candidate.passwordHash();
    boolean matches = passwords.matches(password, hash);
    if (!matches || candidate == null || candidate.passwordHash() == null) {
      if (candidate != null && candidate.active()) {
        security.login(candidate.id(), false, SessionService.deviceName(request), request.getRemoteAddr());
      }
      throw new ApiException(401, "INVALID_CREDENTIALS", "邮箱或密码错误");
    }
    if (!candidate.active()) throw new ApiException(403, "ACCOUNT_INACTIVE", "当前账号不可登录");
    UserAccount locked = users.lock(candidate.id());
    if (!hash.equals(locked.passwordHash()) || !normalizedEmail.equals(locked.email())) {
      throw new ApiException(401, "INVALID_CREDENTIALS", "邮箱或密码错误");
    }
    users.markLogin(locked.id());
    String token = sessions.issue(locked.id(), request, deviceId);
    security.login(locked.id(), true, SessionService.deviceName(request), request.getRemoteAddr());
    com.studyflow.logging.Trace.bind("userId",locked.id());
    return new LoginView(token, UserProfileView.from(users.require(locked.id())));
  }

  @Transactional
  public void changePassword(SessionService.SessionIdentity session, String current, String next) {
    AccountValidation.newPassword(next);
    if (current.equals(next)) throw ApiException.invalid("新密码不能与当前密码相同");
    security.limit(session.userId(), "PASSWORD_CHANGE", 5, java.time.Duration.ofMinutes(15));
    UserAccount user = users.lock(session.userId());
    if (!sessions.active(session)) throw SessionService.unauthorized();
    verifyPassword(user, current);
    users.changePassword(user.id(), passwords.encode(next));
    sessions.revokeAll(user.id());
    security.audit(user.id(), "PASSWORD_CHANGED");
  }

  public void verifyPassword(UserAccount user, String password) {
    if (user.passwordHash() == null || !passwords.matches(password, user.passwordHash())) {
      throw new ApiException(400, "INCORRECT_PASSWORD", "当前密码错误");
    }
  }

  private String normalizeEmail(String raw) { return raw.strip().toLowerCase(Locale.ROOT); }

  private ApiException emailConflict() { return new ApiException(409, "EMAIL_ALREADY_REGISTERED", "该邮箱已注册"); }

  private static final class IdAlreadyAssigned extends RuntimeException {}
  public record LoginView(String token, UserProfileView user) {}
}
