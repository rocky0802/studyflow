package com.studyflow.user;

import com.studyflow.auth.AccountValidation;
import com.studyflow.common.ApiException;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.location.entity.UserLocationPreference;
import com.studyflow.location.mapper.UserLocationPreferenceMapper;
import com.studyflow.location.vo.LocationVO;
import com.studyflow.workspace.mapper.WorkspaceReadRepository;
import com.studyflow.workspace.service.WorkspaceService;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {
  private final UserRepository users;
  private final JdbcTemplate jdbc;
  private final UserLocationPreferenceMapper preferences;
  private final WorkspaceReadRepository workspaceReads;
  private final WorkspaceService workspace;

  public UserProfileService(UserRepository users, JdbcTemplate jdbc, UserLocationPreferenceMapper preferences,
                            WorkspaceReadRepository workspaceReads, WorkspaceService workspace) {
    this.users = users;
    this.jdbc = jdbc;
    this.preferences = preferences;
    this.workspaceReads = workspaceReads;
    this.workspace = workspace;
  }

  public UserLocationPreference location(long userId) {
    return preferences.selectOne(Wrappers.<UserLocationPreference>lambdaQuery()
        .eq(UserLocationPreference::getUserId, userId));
  }

  public String encryptedAmapKey(long userId) {
    UserLocationPreference row = preferences.selectOne(Wrappers.<UserLocationPreference>lambdaQuery()
        .select(UserLocationPreference::getEncryptedAmapKey)
        .eq(UserLocationPreference::getUserId, userId));
    return row == null ? null : row.getEncryptedAmapKey();
  }

  @Transactional
  public void setEncryptedAmapKey(long userId, String encrypted) {
    if (encrypted != null) ensurePreferences(userId);
    preferences.update(null, Wrappers.<UserLocationPreference>lambdaUpdate()
        .eq(UserLocationPreference::getUserId, userId)
        .set(UserLocationPreference::getEncryptedAmapKey, encrypted));
  }

  private void ensurePreferences(long userId) {
    // Serialize first writes even when this account has no preferences row yet.
    users.lock(userId);
    UserLocationPreference row = location(userId);
    if (row == null) {
      row = new UserLocationPreference();
      row.setUserId(userId);
      preferences.insert(row);
    }
  }

  @Transactional
  public UserLocationPreference saveLocation(long userId, LocationVO value) {
    ensurePreferences(userId);
    // Explicit nulls remove previous geocoding metadata on a manual edit.
    preferences.update(null, Wrappers.<UserLocationPreference>lambdaUpdate()
        .eq(UserLocationPreference::getUserId, userId)
        .set(UserLocationPreference::getCountry, value.country())
        .set(UserLocationPreference::getCountryCode, value.countryCode())
        .set(UserLocationPreference::getProvince, value.province())
        .set(UserLocationPreference::getCity, value.city())
        .set(UserLocationPreference::getCityCode, value.cityCode())
        .set(value.timezone() != null, UserLocationPreference::getTimezone, value.timezone())
        .set(UserLocationPreference::getLocationSource, value.source().name())
        .set(UserLocationPreference::getLocationUpdatedAt, Instant.now()));
    return location(userId);
  }

  public UserProfileView get(long user) { return UserProfileView.from(users.require(user)); }

  @Transactional
  public UserProfileView update(long id, String username, String bio) {
    UserAccount user = users.lock(id);
    if (username == null && bio == null) throw ApiException.invalid("请提供用户名或个人简介");
    String name = username == null ? user.username() : AccountValidation.username(username);
    String description = bio == null ? user.bio() : bio.strip();
    if (description != null && description.codePointCount(0, description.length()) > 200) {
      throw ApiException.invalid("个人简介不能超过 200 个字符");
    }
    users.updateProfile(id, name, description);
    return get(id);
  }

  @Transactional(readOnly = true)
  public Statistics statistics(long userId) {
    var time = workspace.studyTime(userId, Instant.now());
    return new Statistics(time.totalSeconds()/60, conversationCount(userId), noteCount(userId),
        workspaceReads.completedTasks(userId), ocrCount(userId), time.todaySeconds(), time.weekSeconds(), time.monthSeconds(), time.totalSeconds());
  }

  @Transactional(readOnly = true)
  public DataCounts dataCounts(long userId) {
    return new DataCounts(conversationCount(userId),
        jdbc.queryForObject("SELECT COUNT(*) FROM knowledge_base WHERE user_id=?", Long.class, userId),
        noteCount(userId), jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_recordings WHERE user_id=? AND audio_key IS NOT NULL", Long.class, userId),
        ocrCount(userId),
        jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_scheduled_tasks WHERE user_id=? AND deleted_at IS NULL", Long.class, userId),
        workspaceReads.documents(userId).total(),
        jdbc.queryForObject("SELECT COALESCE(SUM(file_size),0) FROM knowledge_document WHERE user_id=?",Long.class,userId));
  }

  private long conversationCount(long id) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM chat_conversations WHERE user_id=?", Long.class, id);
  }

  private long noteCount(long id) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_notes WHERE user_id=? AND deleted_at IS NULL", Long.class, id);
  }

  private long ocrCount(long id) {
    return jdbc.queryForObject("SELECT COUNT(DISTINCT file_id) FROM ocr_tasks WHERE user_id=? AND task_status='COMPLETED'", Long.class, id);
  }

  public record Statistics(long totalStudyMinutes, long totalConversations, long totalNotes, long completedTasks, long totalOcrRecords,
                           long todayStudySeconds, long weekStudySeconds, long monthStudySeconds, long totalStudySeconds) {}
  public record DataCounts(long conversations, long knowledge, long notes, Long recordings, Long ocr, long tasks,
                           long knowledgeDocuments,long knowledgeStorageBytes) {}
}
