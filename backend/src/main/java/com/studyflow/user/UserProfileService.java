package com.studyflow.user;

import com.studyflow.auth.AccountValidation;
import com.studyflow.common.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserProfileService {
  private final UserRepository users;
  private final JdbcTemplate jdbc;

  public UserProfileService(UserRepository users, JdbcTemplate jdbc) {
    this.users = users;
    this.jdbc = jdbc;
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

  public Statistics statistics(long userId) { return new Statistics(null, conversationCount(userId), noteCount(userId), null); }

  public DataCounts dataCounts(long userId) { return new DataCounts(conversationCount(userId), null, noteCount(userId), null, null, null); }

  private long conversationCount(long id) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM chat_conversations WHERE user_id=?", Long.class, id);
  }

  private long noteCount(long id) {
    try { return jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_notes WHERE user_id=? AND deleted_at IS NULL", Long.class, id); }
    catch (org.springframework.dao.DataAccessException ignored) { return 0; }
  }

  public record Statistics(Long totalStudyMinutes, Long totalConversations, Long totalNotes, Long completedTasks) {}
  public record DataCounts(Long conversations, Long knowledge, Long notes, Long recordings, Long ocr, Long tasks) {}
}
