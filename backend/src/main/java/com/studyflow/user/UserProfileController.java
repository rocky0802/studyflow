package com.studyflow.user;

import com.studyflow.auth.AuthService;
import com.studyflow.auth.SessionService;
import com.studyflow.common.ApiException;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class UserProfileController {
  private final CurrentUser current;
  private final UserProfileService profiles;
  private final AvatarService avatars;
  private final UserRepository users;
  private final SessionService sessions;
  private final AuthService auth;
  private final UserEmailService email;
  private final UserSecurityRecords security;
  private final UserDataService data;
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public UserProfileController(CurrentUser current, UserProfileService profiles, AvatarService avatars,
      UserRepository users, SessionService sessions, AuthService auth, UserEmailService email,
      UserSecurityRecords security, UserDataService data, JdbcTemplate jdbc, ObjectMapper json) {
    this.current = current;
    this.profiles = profiles;
    this.avatars = avatars;
    this.users = users;
    this.sessions = sessions;
    this.auth = auth;
    this.email = email;
    this.security = security;
    this.data = data;
    this.jdbc = jdbc;
    this.json = json;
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
      result.add(new SessionService.SessionView(session.sessionId(), "升级前登录设备", "未知浏览器", "未知系统",
          java.time.Instant.now(), java.time.Instant.now(), true));
    }
    return ApiResponse.ok(result);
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
        .contentType(MediaType.APPLICATION_JSON).body(data.download(current.require(request), id));
  }

  @PostMapping("/data/delete")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void deleteData(HttpServletRequest request, @RequestBody DataDelete body) {
    data.delete(current.require(request), body.type());
  }

  @PostMapping("/deletion/request")
  public ApiResponse<UserDataService.DeletionChallenge> requestDeletion(HttpServletRequest request, @RequestBody DeletionRequest body) {
    return ApiResponse.ok(data.requestDeletion(current.session(request), body.currentPassword()));
  }

  @PostMapping("/deletion/confirm")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void confirmDeletion(HttpServletRequest request, @RequestBody DeletionConfirmation body) {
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
  }

  @PostMapping("/bindings/qq/code")
  public ApiResponse<Void> qqCode(HttpServletRequest request) {
    current.require(request);
    throw new ApiException(501, "QQ_BINDING_UNAVAILABLE", "QQ Bot 一次性身份验证接口尚未接入");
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
  public ApiResponse<LearningProfile> learning(HttpServletRequest request) {
    long user = current.require(request);
    return jdbc.query("SELECT * FROM studyflow_user_learning_profiles WHERE user_id=?", (r, n) ->
        new LearningProfile(text(r.getString("school")), text(r.getString("education_level")), text(r.getString("major")),
            text(r.getString("grade")), readList(r.getString("learning_directions")), readList(r.getString("learning_goals")),
            text(r.getString("goal_description")), r.getObject("daily_target_minutes", Integer.class), text(r.getString("knowledge_level")),
            readList(r.getString("learning_styles")), readList(r.getString("preferred_study_periods")),
            r.getBoolean("personalization_enabled"), r.getString("answer_detail"), r.getBoolean("practical_examples"),
            r.getBoolean("code_examples"), r.getBoolean("review_questions"), r.getBoolean("adaptive_difficulty")),
        user).stream().findFirst().map(ApiResponse::ok).orElseGet(() -> ApiResponse.ok(LearningProfile.empty()));
  }

  @PutMapping("/learning-profile")
  @Transactional
  public ApiResponse<LearningProfile> saveLearning(HttpServletRequest request, @Valid @RequestBody LearningProfile profile) {
    long user = current.require(request);
    if (profile.dailyTargetMinutes() != null && (profile.dailyTargetMinutes() < 5 || profile.dailyTargetMinutes() > 1440)) throw ApiException.invalid("每日目标应在 5～1440 分钟之间");
    if (!List.of("concise", "balanced", "detailed").contains(profile.answerDetail())) throw ApiException.invalid("回答详细程度无效");
    validateList(profile.learningDirections(), "学习方向"); validateList(profile.learningGoals(), "学习目标");
    validateList(profile.learningStyles(), "学习方式"); validateList(profile.preferredStudyPeriods(), "学习时间段");
    if (profile.goalDescription() != null && profile.goalDescription().codePointCount(0, profile.goalDescription().length()) > 1000) throw ApiException.invalid("学习目标不能超过 1000 个字符");
    jdbc.update("""
        INSERT INTO studyflow_user_learning_profiles(user_id,school,education_level,major,grade,learning_directions,
        learning_goals,goal_description,daily_target_minutes,knowledge_level,learning_styles,preferred_study_periods,
        personalization_enabled,answer_detail,practical_examples,code_examples,review_questions,adaptive_difficulty)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
        ON DUPLICATE KEY UPDATE school=VALUES(school),education_level=VALUES(education_level),major=VALUES(major),
        grade=VALUES(grade),learning_directions=VALUES(learning_directions),learning_goals=VALUES(learning_goals),
        goal_description=VALUES(goal_description),daily_target_minutes=VALUES(daily_target_minutes),
        knowledge_level=VALUES(knowledge_level),learning_styles=VALUES(learning_styles),
        preferred_study_periods=VALUES(preferred_study_periods),personalization_enabled=VALUES(personalization_enabled),
        answer_detail=VALUES(answer_detail),practical_examples=VALUES(practical_examples),code_examples=VALUES(code_examples),
        review_questions=VALUES(review_questions),adaptive_difficulty=VALUES(adaptive_difficulty)
        """, user, blank(profile.school()), blank(profile.educationLevel()), blank(profile.major()), blank(profile.grade()),
        writeList(profile.learningDirections()), writeList(profile.learningGoals()), blank(profile.goalDescription()),
        profile.dailyTargetMinutes(), blank(profile.knowledgeLevel()), writeList(profile.learningStyles()),
        writeList(profile.preferredStudyPeriods()), profile.personalizationEnabled(), profile.answerDetail(),
        profile.practicalExamples(), profile.codeExamples(), profile.reviewQuestions(), profile.adaptiveDifficulty());
    return ApiResponse.ok(learning(request).data());
  }

  @GetMapping("/preferences")
  public ApiResponse<UserPreferences> preferences(HttpServletRequest request) {
    return jdbc.query("SELECT * FROM studyflow_user_preferences WHERE user_id=?", (r, n) ->
        new UserPreferences(r.getString("theme"), r.getString("language"), r.getString("timezone"),
            r.getInt("font_size"), r.getString("default_model_id"), r.getBoolean("notification_enabled"),
            r.getBoolean("email_notification"), r.getBoolean("qq_notification")), current.require(request))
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
    if (value.defaultModelId() != null && jdbc.query("""
        SELECT m.id FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE p.user_id=? AND m.id=?
        """, (r, n) -> r.getString(1), user, value.defaultModelId()).isEmpty()) throw ApiException.missing();
    jdbc.update("""
        INSERT INTO studyflow_user_preferences(user_id,theme,language,timezone,font_size,default_model_id,notification_enabled,email_notification,qq_notification)
        VALUES(?,?,?,?,?,?,?,?,?)
        ON DUPLICATE KEY UPDATE theme=VALUES(theme),language=VALUES(language),timezone=VALUES(timezone),
        font_size=VALUES(font_size),default_model_id=VALUES(default_model_id),notification_enabled=VALUES(notification_enabled),
        email_notification=VALUES(email_notification),qq_notification=VALUES(qq_notification)
        """, user, value.theme(), value.language(), value.timezone(), value.fontSize(), value.defaultModelId(),
        value.notificationEnabled(), value.emailNotification(), value.qqNotification());
    return ApiResponse.ok(preferences(request).data());
  }

  private List<String> readList(String raw) {
    try { return raw == null ? List.of() : json.readValue(raw, new TypeReference<>() {}); }
    catch (JsonProcessingException e) { throw new ApiException(500, "PROFILE_DATA_INVALID", "学习档案数据无法读取"); }
  }

  private String writeList(List<String> list) {
    try { return json.writeValueAsString(list == null ? List.of() : list); }
    catch (JsonProcessingException e) { throw new IllegalStateException("Unable to serialize a validated list", e); }
  }

  private void validateList(List<String> list, String label) {
    if (list.size() > 20 || list.stream().anyMatch(value -> value == null || value.strip().isEmpty() || value.codePointCount(0, value.length()) > 30 || value.codePoints().anyMatch(Character::isISOControl))) {
      throw ApiException.invalid(label + "数据无效，每项限 30 个字符且最多 20 项");
    }
  }

  private String blank(String value) { return value == null || value.isBlank() ? null : value.strip(); }

  private String text(String value) { return value == null ? "" : value; }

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
  public record DataDelete(String type, String scope) {}
  public record DeletionRequest(@NotBlank String currentPassword) {}
  public record DeletionConfirmation(@NotBlank String requestId, @NotBlank String confirmation) {}
  public record LearningProfile(String school,String educationLevel,String major,String grade,List<String> learningDirections,
      List<String> learningGoals,String goalDescription,Integer dailyTargetMinutes,String knowledgeLevel,
      List<String> learningStyles,List<String> preferredStudyPeriods,boolean personalizationEnabled,String answerDetail,
      boolean practicalExamples,boolean codeExamples,boolean reviewQuestions,boolean adaptiveDifficulty) {
    public LearningProfile {
      learningDirections = learningDirections == null ? List.of() : List.copyOf(learningDirections);
      learningGoals = learningGoals == null ? List.of() : List.copyOf(learningGoals);
      learningStyles = learningStyles == null ? List.of() : List.copyOf(learningStyles);
      preferredStudyPeriods = preferredStudyPeriods == null ? List.of() : List.copyOf(preferredStudyPeriods);
      answerDetail = answerDetail == null ? "balanced" : answerDetail;
    }
    static LearningProfile empty() { return new LearningProfile("","","","",List.of(),List.of(),"",null,"",List.of(),List.of(),false,"balanced",false,false,false,false); }
  }
  public record UserPreferences(String theme,String language,String timezone,int fontSize,String defaultModelId,
      boolean notificationEnabled,boolean emailNotification,boolean qqNotification) {
    static UserPreferences defaults() { return new UserPreferences("system","zh-CN","Asia/Shanghai",14,null,true,true,false); }
  }
  public record BindingView(String id,String platform,String status,String maskedIdentifier,java.time.Instant boundAt) {}
}
