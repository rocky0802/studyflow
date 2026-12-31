package com.studyflow.common.security;

import com.studyflow.auth.SessionService;
import com.studyflow.auth.SessionService.SessionIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {
  private static final String ATTRIBUTE = CurrentUser.class.getName() + ".session";
  private final SessionService sessions;

  public CurrentUser(SessionService sessions) { this.sessions = sessions; }

  public long require(HttpServletRequest request) { return session(request).userId(); }

  public SessionIdentity session(HttpServletRequest request) {
    if (request.getAttribute(ATTRIBUTE) instanceof SessionIdentity value) return value;
    String header = request.getHeader("Authorization");
    if (header == null || !header.startsWith("Bearer ") || !(header.length() == 50 || header.length() == 71)) {
      throw SessionService.unauthorized();
    }
    SessionIdentity value = sessions.resolve(header.substring(7));
    com.studyflow.logging.Trace.bind("userId",value.userId());
    sessions.touch(value);
    request.setAttribute(ATTRIBUTE, value);
    return value;
  }
}
