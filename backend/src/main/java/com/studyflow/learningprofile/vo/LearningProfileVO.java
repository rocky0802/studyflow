package com.studyflow.learningprofile.vo;

import java.util.List;

public record LearningProfileVO(String school, String educationLevel, String major, String grade,
    List<String> learningDirections, List<String> learningGoals, String goalDescription, Integer dailyTargetMinutes,
    String knowledgeLevel, List<String> learningStyles, List<String> preferredStudyPeriods,
    boolean personalizationEnabled, String answerDetail, boolean practicalExamples, boolean codeExamples,
    boolean reviewQuestions, boolean adaptiveDifficulty) {}
