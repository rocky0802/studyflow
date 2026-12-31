package com.studyflow.learningprofile.entity;

import com.baomidou.mybatisplus.annotation.*;

@TableName("studyflow_user_learning_profiles")
public class LearningProfile {
  @TableId(type = IdType.AUTO)
  private Long id;
  @TableField(updateStrategy = FieldStrategy.NEVER)
  private Long userId;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String school;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String educationLevel;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String major;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String grade;
  private String learningDirections;
  private String learningGoals;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String goalDescription;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private Integer dailyTargetMinutes;
  @TableField(updateStrategy = FieldStrategy.ALWAYS)
  private String knowledgeLevel;
  private String learningStyles;
  private String preferredStudyPeriods;
  private boolean personalizationEnabled;
  private String answerDetail = "balanced";
  private boolean practicalExamples;
  private boolean codeExamples;
  private boolean reviewQuestions;
  private boolean adaptiveDifficulty;

  public Long getId() { return id; }
  public Long getUserId() { return userId; }
  public void setUserId(Long value) { userId = value; }
  public String getSchool() { return school; }
  public void setSchool(String value) { school = value; }
  public String getEducationLevel() { return educationLevel; }
  public void setEducationLevel(String value) { educationLevel = value; }
  public String getMajor() { return major; }
  public void setMajor(String value) { major = value; }
  public String getGrade() { return grade; }
  public void setGrade(String value) { grade = value; }
  public String getLearningDirections() { return learningDirections; }
  public void setLearningDirections(String value) { learningDirections = value; }
  public String getLearningGoals() { return learningGoals; }
  public void setLearningGoals(String value) { learningGoals = value; }
  public String getGoalDescription() { return goalDescription; }
  public void setGoalDescription(String value) { goalDescription = value; }
  public Integer getDailyTargetMinutes() { return dailyTargetMinutes; }
  public void setDailyTargetMinutes(Integer value) { dailyTargetMinutes = value; }
  public String getKnowledgeLevel() { return knowledgeLevel; }
  public void setKnowledgeLevel(String value) { knowledgeLevel = value; }
  public String getLearningStyles() { return learningStyles; }
  public void setLearningStyles(String value) { learningStyles = value; }
  public String getPreferredStudyPeriods() { return preferredStudyPeriods; }
  public void setPreferredStudyPeriods(String value) { preferredStudyPeriods = value; }
  public boolean isPersonalizationEnabled() { return personalizationEnabled; }
  public void setPersonalizationEnabled(boolean value) { personalizationEnabled = value; }
  public String getAnswerDetail() { return answerDetail; }
  public void setAnswerDetail(String value) { answerDetail = value; }
  public boolean isPracticalExamples() { return practicalExamples; }
  public void setPracticalExamples(boolean value) { practicalExamples = value; }
  public boolean isCodeExamples() { return codeExamples; }
  public void setCodeExamples(boolean value) { codeExamples = value; }
  public boolean isReviewQuestions() { return reviewQuestions; }
  public void setReviewQuestions(boolean value) { reviewQuestions = value; }
  public boolean isAdaptiveDifficulty() { return adaptiveDifficulty; }
  public void setAdaptiveDifficulty(boolean value) { adaptiveDifficulty = value; }
}
