package com.studyflow.learningprofile.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.learningprofile.dto.LearningProfileUpdateDTO;
import com.studyflow.learningprofile.entity.LearningProfile;
import com.studyflow.learningprofile.mapper.LearningProfileMapper;
import com.studyflow.learningprofile.service.LearningProfileService;
import com.studyflow.learningprofile.vo.LearningProfileVO;
import com.studyflow.user.UserRepository;
import com.studyflow.learning.LearningPreferences;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningProfileServiceImpl implements LearningProfileService {
  private final LearningProfileMapper profiles;
  private final UserRepository users;
  private final ObjectMapper json;

  private final LearningPreferences preferences;
  public LearningProfileServiceImpl(LearningProfileMapper profiles, UserRepository users, ObjectMapper json,LearningPreferences preferences) {
    this.preferences=preferences;
    this.profiles = profiles;
    this.users = users;
    this.json = json;
  }

  private LambdaQueryWrapper<LearningProfile> owned(long userId) {
    return Wrappers.<LearningProfile>lambdaQuery().eq(LearningProfile::getUserId, userId);
  }

  @Override public LearningProfileVO get(long userId) {
    var row = profiles.selectOne(owned(userId));
    return view(row == null ? new LearningProfile() : row);
  }

  @Override public Optional<LearningProfileVO> authorizedForChat(long userId) {
    // Read consent and data together. The original consent explicitly excludes the school.
    var query = owned(userId).eq(LearningProfile::isPersonalizationEnabled, true)
        .select(LearningProfile.class, field -> !Set.of("school", "userId").contains(field.getProperty()));
    return Optional.ofNullable(profiles.selectOne(query)).map(this::view);
  }

  @Override @Transactional
  public LearningProfileVO save(long userId, LearningProfileUpdateDTO p) {
    users.lock(userId); // Serialize first writes even when the profile row does not exist yet.
    if(p.dailyTargetMinutes()!=null) preferences.goal(userId,p.dailyTargetMinutes());
    var row = new LearningProfile();
    row.setUserId(userId);
    row.setSchool(nullable(p.school()));
    row.setEducationLevel(nullable(p.educationLevel()));
    row.setMajor(nullable(p.major()));
    row.setGrade(nullable(p.grade()));
    row.setLearningDirections(write(p.learningDirections()));
    row.setLearningGoals(write(p.learningGoals()));
    row.setGoalDescription(nullable(p.goalDescription()));
    row.setDailyTargetMinutes(p.dailyTargetMinutes());
    row.setKnowledgeLevel(nullable(p.knowledgeLevel()));
    row.setLearningStyles(write(p.learningStyles()));
    row.setPreferredStudyPeriods(write(p.preferredStudyPeriods()));
    row.setPersonalizationEnabled(p.personalizationEnabled());
    row.setAnswerDetail(Objects.requireNonNullElse(p.answerDetail(), "balanced"));
    row.setPracticalExamples(p.practicalExamples());
    row.setCodeExamples(p.codeExamples());
    row.setReviewQuestions(p.reviewQuestions());
    row.setAdaptiveDifficulty(p.adaptiveDifficulty());
    if (profiles.exists(owned(userId))) profiles.update(row, owned(userId));
    else profiles.insert(row);
    preferences.invalidateSuggestions(userId);
    return get(userId);
  }

  private LearningProfileVO view(LearningProfile row) {
    return new LearningProfileVO(text(row.getSchool()), text(row.getEducationLevel()), text(row.getMajor()),
        text(row.getGrade()), read(row.getLearningDirections()), read(row.getLearningGoals()),
        text(row.getGoalDescription()), row.getDailyTargetMinutes(), text(row.getKnowledgeLevel()),
        read(row.getLearningStyles()), read(row.getPreferredStudyPeriods()), row.isPersonalizationEnabled(),
        row.getAnswerDetail(), row.isPracticalExamples(), row.isCodeExamples(), row.isReviewQuestions(),
        row.isAdaptiveDifficulty());
  }

  private String nullable(String value) { return value == null || value.isBlank() ? null : value.strip(); }
  private String text(String value) { return Objects.requireNonNullElse(value, ""); }

  private String write(List<String> items) {
    try { return json.writeValueAsString(items == null ? List.of() : items); }
    catch (JsonProcessingException e) { throw new IllegalStateException("Unable to serialize profile list",e); }
  }

  private List<String> read(String raw) {
    if (raw == null) return List.of();
    try {
      // H2 JSON may wrap a bound JDBC string in an extra pair of JSON quotes.
      if (raw.startsWith("\"")) raw = json.readValue(raw, String.class);
      return json.readValue(raw, new TypeReference<List<String>>() {});
    } catch (JsonProcessingException e) {
      throw new ApiException(500, "PROFILE_DATA_INVALID", "学习档案数据无法读取",e);
    }
  }
}
