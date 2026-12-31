package com.studyflow.chat.context;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.studyflow.learningprofile.vo.LearningProfileVO;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** The only profile fields permitted in model input. Never serialize the entity or API view. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
record LearningProfileContext(String educationLevel, String major, String grade, List<String> learningDirections,
    List<String> learningGoals, String goalDescription, Integer dailyTargetMinutes, String knowledgeLevel,
    List<String> learningStyles, List<String> preferredStudyPeriods, String answerDetail,
    Boolean practicalExamples, Boolean codeExamples, Boolean reviewQuestions, Boolean adaptiveDifficulty) {
  private static final Pattern SENSITIVE = Pattern.compile(
      "(?i)密码|口令|授权码|密钥|验证码|password|passwd|api[ _-]?key|secret|token|bearer\\s|sk-[a-z0-9_-]+|"
      + "[\\w.+-]+@[\\w.-]+|\\$2[aby]\\$|\\$argon2|[a-z0-9_+/=-]{32,}|1[3-9]\\d{9}");

  static LearningProfileContext from(LearningProfileVO p) {
    return new LearningProfileContext(clean(p.educationLevel(), 40), clean(p.major(), 64), clean(p.grade(), 40),
        tags(p.learningDirections()), tags(p.learningGoals()), clean(p.goalDescription(), 300), p.dailyTargetMinutes(),
        clean(p.knowledgeLevel(), 40), tags(p.learningStyles()), tags(p.preferredStudyPeriods()),
        "concise".equals(p.answerDetail()) || "detailed".equals(p.answerDetail()) ? p.answerDetail() : null,
        p.practicalExamples() ? true : null, p.codeExamples() ? true : null,
        p.reviewQuestions() ? true : null, p.adaptiveDifficulty() ? true : null);
  }

  private static List<String> tags(List<String> values) {
    return values.stream().map(s -> clean(s, 30)).filter(Objects::nonNull).distinct().limit(6).toList();
  }

  private static String clean(String raw, int max) {
    if (raw == null || raw.isBlank() || SENSITIVE.matcher(raw).find()) return null;
    String value = raw.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+", " ").strip();
    return value.codePointCount(0, value.length()) <= max ? value : value.substring(0, value.offsetByCodePoints(0, max));
  }
}
