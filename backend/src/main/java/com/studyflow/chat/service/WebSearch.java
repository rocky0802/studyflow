package com.studyflow.chat.service;

import com.studyflow.chat.dto.ChatTools.Evidence;
import com.studyflow.chat.entity.ChatToolSettings;
import com.studyflow.model.client.CallControl;
import java.util.List;

public interface WebSearch {
  String type();
  String baseUrl();
  boolean requiresKey();
  String validateBase(String base);
  List<Evidence> search(ChatToolSettings settings,String query,CallControl control);
}
