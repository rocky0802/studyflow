package com.studyflow.learningprofile.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record LearningProfileUpdateDTO(
    @Size(max=200) String school, @Size(max=40) String educationLevel,
    @Size(max=200) String major, @Size(max=80) String grade,
    @Size(max=20) List<@NotBlank @Size(max=30) @Pattern(regexp="[^\\p{Cc}]+") String> learningDirections,
    @Size(max=20) List<@NotBlank @Size(max=30) @Pattern(regexp="[^\\p{Cc}]+") String> learningGoals,
    @Size(max=1000) String goalDescription, @Min(5) @Max(600) Integer dailyTargetMinutes,
    @Size(max=40) String knowledgeLevel,
    @Size(max=20) List<@NotBlank @Size(max=30) @Pattern(regexp="[^\\p{Cc}]+") String> learningStyles,
    @Size(max=20) List<@NotBlank @Size(max=30) @Pattern(regexp="[^\\p{Cc}]+") String> preferredStudyPeriods,
    boolean personalizationEnabled, @Pattern(regexp="concise|balanced|detailed") String answerDetail,
    boolean practicalExamples, boolean codeExamples, boolean reviewQuestions, boolean adaptiveDifficulty) {}
