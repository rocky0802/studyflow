package com.studyflow.user;

import com.studyflow.auth.AuthService;
import com.studyflow.auth.SessionService;
import com.studyflow.bot.QqBindingService;
import com.studyflow.common.ApiException;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.learningprofile.dto.LearningProfileUpdateDTO;
import com.studyflow.learningprofile.service.LearningProfileService;
import com.studyflow.learningprofile.vo.LearningProfileVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.ZoneId;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/users/me")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class UserProfileController {
  private final CurrentUser current;
  private final UserProfileService profiles;
  private final AvatarService avatars;
  private final LearningProfileService learningProfiles;
  private final com.studyflow.model.service.ModelService models;
  private final SessionService sessions;
  private final AuthService auth;
  private final UserEmailService email;
  private final UserSecurityRecords security;
  private final UserDataService data;
  private final JdbcTemplate jdbc;
  private final QqBindingService qqBindings;

  public UserProfileController(CurrentUser current, UserProfileService profiles, AvatarService avatars,
      LearningProfileService learningProfiles, SessionService sessions, AuthService auth, UserEmailService email,
      UserSecurityRecords security, UserDataService data, JdbcTemplate jdbc, com.studyflow.model.service.ModelService models, QqBindingService qqBindings) {
    this.qqBindings = qqBindings;
    this.models = models;
    this.current = current;
    this.profiles = profiles;
    this.avatars = avatars;
    this.learningProfiles = learningProfiles;
    this.sessions = sessions;
    this.auth = auth;
    this.email = email;
    this.security = security;
    this.data = data;
    this.jdbc = jdbc;
  }

  @GetMapping
  public ApiResponse<UserProfileView> me(HttpServletRequest request) { return ApiResponse.ok(profiles.get(current.require(request))); }

  @PatchMapping
  public ApiResponse<UserProfileView> update(HttpServletRequest request, @Valid @RequestBody ProfilePatch patch) {
    return ApiResponse.ok(profiles.update(current.require(request), patch.username(), patch.bio()));
  }

  @PostMapping(value="/avatar", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public ApiResponse<UserProfileView> upload(HttpServletRequest request, @RequestPart("file") MultipartFile file) {
    return ApiResponse.ok(avatars.upload(current.require(request), file));
  }

  @DeleteMapping("/avatar")
  public ApiResponse<UserProfileView> reset(HttpServletRequest request) {
    return ApiResponse.ok(avatars.reset(current.require(request)));
  }

  @GetMapping("/avatar/{key:.+}")
  public ResponseEntity<org.springframework.core.io.Resource> avatar(HttpServletRequest request, @PathVariable String key) {
    return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
        .header("X-Content-Type-Options", "nosniff").body(avatars.readPublic(key));
  }

  @GetMapping("/statistics")
  public ApiResponse<UserProfileService.Statistics> statistics(HttpServletRequest request) {
    return ApiResponse.ok(profiles.statistics(current.require(request)));
  }

  @GetMapping("/data/statistics")
  public ApiResponse<UserProfileService.DataCounts> counts(HttpServletRequest request) {
    return ApiResponse.ok(profiles.dataCounts(current.require(request)));
  }

  @GetMapping("/sessions")
  public ApiResponse<List<SessionService.SessionView>> sessionList(HttpServletRequest request) {
    var session = current.session(request);
    var result = new java.util.ArrayList<>(sessions.list(session));
    if (session.sessionId().startsWith("legacy:")) {
      result.add(new SessionService.SessionView("legacy-current", "当前历史会话（设备未识别）", "未知浏览器", "未知系统",
          "未知设备",null,null,true));
    }
    return ApiResponse.ok(result);
  }

  @DeleteMapping("/sessions/others")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void revokeOthers(HttpServletRequest request) {
    sessions.revokeOthers(current.session(request));
  }

  @DeleteMapping("/sessions/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void revoke(HttpServletRequest request, @PathVariable String id) {
    sessions.revoke(current.session(request), id, false);
  }

  @PostMapping("/password/change")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void changePassword(HttpServletRequest request, @Valid @RequestBody PasswordChange change) {
    auth.changePassword(current.session(request), change.currentPassword(), change.newPassword());
  }

  @GetMapping("/login-history")
  public ApiResponse<UserSecurityRecords.LoginHistory> loginHistory(HttpServletRequest request,
      @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="5") int pageSize) {
    return ApiResponse.ok(security.history(current.require(request), page, pageSize));
  }

  @PostMapping("/email/verification-code")
  public ApiResponse<UserEmailService.Challenge> requestEmailVerification(HttpServletRequest request) {
    return ApiResponse.ok(email.issue(current.session(request), UserEmailService.Purpose.VERIFY, null, null));
  }

  @PostMapping("/email/verify")
  public ApiResponse<UserProfileView> verifyEmail(HttpServletRequest request, @Valid @RequestBody EmailConfirmation confirmation) {
    return ApiResponse.ok(email.confirm(current.session(request), UserEmailService.Purpose.VERIFY, confirmation.requestId(), confirmation.code()));
  }

  @PostMapping("/email/change/request")
  public ApiResponse<UserEmailService.Challenge> requestEmail(HttpServletRequest request, @Valid @RequestBody EmailChange change) {
    var session = current.session(request);
    return ApiResponse.ok(email.request(session.userId(), session, change.newEmail(), change.currentPassword()));
  }

  @PostMapping("/email/change/confirm")
  public ApiResponse<UserProfileView> confirmEmail(HttpServletRequest request, @Valid @RequestBody EmailConfirmation change) {
    var session = current.session(request);
    return ApiResponse.ok(email.confirm(session.userId(), session, change.requestId(), change.code()));
  }

  @PostMapping("/data/export")
  public ApiResponse<UserDataService.ExportJob> export(HttpServletRequest request, @RequestBody ExportRequest body) {
    return ApiResponse.ok(data.export(current.require(request), body.types(), body.format()));
  }

  @GetMapping("/data/export/{id}")
  public ApiResponse<UserDataService.ExportJob> exportStatus(HttpServletRequest request, @PathVariable String id) {
    return ApiResponse.ok(data.status(current.require(request), id));
  }

  @GetMapping("/data/export/{id}/download")
  public ResponseEntity<byte[]> downloadExport(HttpServletRequest request, @PathVariable String id) {
    return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=studyflow-data.json")
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .contentType(MediaType.APPLICATION_JSON).body(data.download(current.require(request), id));
  }

  @PostMapping("/data/delete")
  public ApiResponse<UserDataService.DeleteResult> deleteData(HttpServletRequest request, @RequestBody DataDelete body) {
    return ApiResponse.ok(data.delete(current.require(request), body.type(), body.scope(), body.confirmation()));
  }

  @PostMapping("/deletion/request")
  public ApiResponse<UserDataService.DeletionChallenge> requestDeletion(HttpServletRequest request, @Valid @RequestBody DeletionRequest body) {
    return ApiResponse.ok(data.requestDeletion(current.session(request), body.currentPassword()));
  }

  @PostMapping("/deletion/confirm")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void confirmDeletion(HttpServletRequest request, @Valid @RequestBody DeletionConfirmation body) {
    data.confirmDeletion(current.session(request), body.requestId(), body.confirmation());
  }

  @GetMapping("/bindings")
  public ApiResponse<List<BindingView>> bindings(HttpServletRequest request) {
    return ApiResponse.ok(jdbc.query("""
        SELECT id,platform,external_user_id,bound_at FROM studyflow_user_bindings
        WHERE user_id=? ORDER BY platform
        """, (r, n) -> new BindingView(Long.toString(r.getLong("id")), r.getString("platform"), "bound",
        mask(r.getString("external_user_id")), UserRepository.timestamp(r, "bound_at")), current.require(request)));
  }

  @DeleteMapping("/bindings/qq")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Transactional
  public void unbindQQ(HttpServletRequest request) {
    long id = current.require(request);
    if (jdbc.update("DELETE FROM studyflow_user_bindings WHERE user_id=? AND platform='qq'", id) != 1) throw ApiException.missing();
    qqBindings.revoke(id);
    jdbc.update("UPDATE studyflow_user_preferences SET qq_notification=FALSE WHERE user_id=?",id);
    security.audit(id,"QQ_UNBOUND");
  }

  @GetMapping("/bindings/qq/bots")
  public ApiResponse<java.util.List<QqBindingService.Option>> qqBots(HttpServletRequest request) {
    return ApiResponse.ok(qqBindings.options(current.require(request)));
  }
  @PostMapping("/bindings/qq/code")
  public ApiResponse<QqBindingService.Code> qqCode(HttpServletRequest request,@RequestParam(required=false) String botId) {
    return ApiResponse.ok(qqBindings.issue(current.require(request),botId));
  }

  @GetMapping("/bindings/qq/status")
  public ApiResponse<BindingView> qqStatus(HttpServletRequest request) {
    return jdbc.query("""
        SELECT id,external_user_id,bound_at FROM studyflow_user_bindings WHERE user_id=? AND platform='qq'
        """, (r, n) -> new BindingView(Long.toString(r.getLong("id")), "qq", "bound", mask(r.getString("external_user_id")),
        UserRepository.timestamp(r, "bound_at")), current.require(request)).stream().findFirst()
        .map(ApiResponse::ok).orElseGet(() -> ApiResponse.ok(new BindingView("", "qq", "unbound", null, null)));
  }

  @GetMapping("/learning-profile")
  public ApiResponse<LearningProfileVO> learning(HttpServletRequest request) {
    return ApiResponse.ok(learningProfiles.get(current.require(request)));
  }

  @PutMapping("/learning-profile")
  public ApiResponse<LearningProfileVO> saveLearning(HttpServletRequest request, @Valid @RequestBody LearningProfileUpdateDTO profile) {
    return ApiResponse.ok(learningProfiles.save(current.require(request), profile));
  }

  @GetMapping("/preferences")
  public ApiResponse<UserPreferences> preferences(HttpServletRequest request) {
    return jdbc.query("SELECT * FROM studyflow_user_preferences WHERE user_id=?", (r, n) ->
        new UserPreferences(r.getString("theme"), r.getString("language"), r.getString("timezone"),
            r.getInt("font_size"), r.getString("default_model_id"), r.getBoolean("notification_enabled"),
            r.getString("notification_options")!=null && r.getBoolean("email_notification"), false), current.require(request))
        .stream().findFirst().map(ApiResponse::ok).orElseGet(() -> ApiResponse.ok(UserPreferences.defaults()));
  }

  @PatchMapping("/preferences")
  @Transactional
  public ApiResponse<UserPreferences> updatePreferences(HttpServletRequest request, @Valid @RequestBody UserPreferences value) {
    if (!List.of("light", "dark", "system").contains(value.theme())) throw ApiException.invalid("主题设置无效");
    if (!List.of("zh-CN", "en-US").contains(value.language())) throw ApiException.invalid("界面语言无效");
    if (value.fontSize() < 12 || value.fontSize() > 20) throw ApiException.invalid("字号应在 12～20 之间");
    try { ZoneId.of(value.timezone()); } catch (Exception e) { throw ApiException.invalid("时区格式无效"); }
    long user = current.require(request);
    if (value.defaultModelId() != null) models.available(user, value.defaultModelId());
    jdbc.update("""
        INSERT INTO studyflow_user_preferences(user_id,theme,language,timezone,font_size,default_model_id)
        VALUES(?,?,?,?,?,?)
        ON DUPLICATE KEY UPDATE theme=VALUES(theme),language=VALUES(language),timezone=VALUES(timezone),
        font_size=VALUES(font_size),default_model_id=VALUES(default_model_id)
        """, user, value.theme(), value.language(), value.timezone(), value.fontSize(), value.defaultModelId());
    return ApiResponse.ok(preferences(request).data());
  }

  private String mask(String value) {
    if (value == null || value.isBlank()) return null;
    int size = value.codePointCount(0, value.length());
    int visible = Math.min(2, size);
    return value.substring(0, value.offsetByCodePoints(0, visible)) + "•••";
  }

  @com.fasterxml.jackson.annotation.JsonIgnoreProperties(value={"id","userId","role","email","status","emailVerified"}, ignoreUnknown=true)
  public record ProfilePatch(@Size(max=80) String username, @Size(max=400) String bio) {}
  public record PasswordChange(@NotBlank @Size(max=512) String currentPassword, @NotBlank @Size(min=8,max=72) String newPassword) {}
  public record EmailChange(@NotBlank @Size(max=512) String currentPassword, @Email @NotBlank @Size(max=255) String newEmail) {}
  public record EmailConfirmation(@NotBlank @Size(max=36) String requestId, @NotBlank @Pattern(regexp="[0-9]{6}") String code) {}
  public record ExportRequest(List<String> types, String format) {}
  public record DataDelete(String type, String scope, String confirmation) {}
  public record DeletionRequest(@NotBlank @Size(max=512) String currentPassword) {}
  public record DeletionConfirmation(@NotBlank @Size(min=36,max=36) String requestId, @NotBlank @Size(max=16) String confirmation) {}
  public record UserPreferences(String theme,String language,String timezone,int fontSize,String defaultModelId,
      boolean notificationEnabled,boolean emailNotification,boolean qqNotification) {
    static UserPreferences defaults() { return new UserPreferences("system","zh-CN","Asia/Shanghai",14,null,true,false,false); }
  }
  public record BindingView(String id,String platform,String status,String maskedIdentifier,java.time.Instant boundAt) {}
}
