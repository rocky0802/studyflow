package com.studyflow.learningprofile.service;

import com.studyflow.learningprofile.dto.LearningProfileUpdateDTO;
import com.studyflow.learningprofile.vo.LearningProfileVO;
import java.util.Optional;

public interface LearningProfileService {
  LearningProfileVO get(long userId);
  LearningProfileVO save(long userId, LearningProfileUpdateDTO profile);
  Optional<LearningProfileVO> authorizedForChat(long userId);
}
