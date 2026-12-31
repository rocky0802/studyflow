package com.studyflow.auth;

import com.studyflow.common.ApiException;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.user.UserProfileView;
import com.studyflow.user.UserEmailService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class AuthController {
  private final AuthService auth;
  private final SessionService sessions;
  private final CurrentUser current;
  private final UserEmailService emails;

  public AuthController(AuthService auth, SessionService sessions, CurrentUser current, UserEmailService emails) {
    this.auth = auth;
    this.sessions = sessions;
    this.current = current;
    this.emails = emails;
  }

  @PostMapping("/password-reset/request")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public void requestReset(@Valid @RequestBody ResetRequest request) {
    emails.requestReset(request.email());
  }

  @PostMapping("/password-reset/confirm")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void confirmReset(@Valid @RequestBody ResetConfirmation request) {
    emails.resetPassword(request.email(), request.code(), request.newPassword());
  }

  public record ResetRequest(@NotBlank @Email @Size(max=255) String email) {}
  public record ResetConfirmation(@NotBlank @Email @Size(max=255) String email,
      @NotBlank @jakarta.validation.constraints.Pattern(regexp="[0-9]{6}") String code,
      @NotBlank @Size(max=72) String newPassword) {}

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  public ApiResponse<UserProfileView> register(@Valid @RequestBody RegisterRequest request) {
    return ApiResponse.ok(auth.register(request.username(), request.email(), request.password()));
  }

  @PostMapping("/login")
  public ApiResponse<AuthService.LoginView> login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
    return ApiResponse.ok(auth.login(request.email(), request.password(), servletRequest, request.deviceId()));
  }

  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(HttpServletRequest request) {
    try {
      var session = current.session(request);
      sessions.revoke(session, session.sessionId(), true);
    } catch (ApiException e) {
      if(e.status()==401)com.studyflow.logging.Events.warn("security","logout_expired",e);
      if (e.status() != 401) throw e;
    }
  }

  public record RegisterRequest(@NotBlank @Size(max = 80) String username,
                                @Email @NotBlank @Size(max = 255) String email,
                                @NotBlank @Size(max = 72) String password) {}

  public record LoginRequest(@Email @NotBlank @Size(max = 255) String email,
                             @NotBlank @Size(max = 512) String password,
                             @jakarta.validation.constraints.Pattern(regexp="[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}") String deviceId) {}
}
