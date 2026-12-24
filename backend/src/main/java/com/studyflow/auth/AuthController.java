package com.studyflow.auth;

import com.studyflow.common.ApiException;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.user.UserProfileView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class AuthController {
  private final AuthService auth;
  private final SessionService sessions;
  private final CurrentUser current;

  public AuthController(AuthService auth, SessionService sessions, CurrentUser current) {
    this.auth = auth;
    this.sessions = sessions;
    this.current = current;
  }

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<UserProfileView> register(@Valid @RequestBody RegisterRequest request) {
    return ApiResponse.ok(auth.register(request.username(), request.email(), request.password()));
  }

  @PostMapping("/login")
  public ApiResponse<AuthService.LoginView> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
    return ApiResponse.ok(auth.login(request.email(), request.password(), servletRequest));
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(HttpServletRequest request) {
    try {
      var session = current.session(request);
      sessions.revoke(session, session.sessionId(), true);
    } catch (ApiException e) {
      if (e.status() != 401) throw e;
    }
  }

  public record RegisterRequest(@NotBlank @Size(max = 80) String username,
                                @Email @NotBlank @Size(max = 255) String email,
                                @NotBlank @Size(max = 72) String password) {}

  public record LoginRequest(@Email @NotBlank @Size(max = 255) String email,
                             @NotBlank @Size(max = 512) String password) {}
}
