package com.studyflow.notification.service;

import com.studyflow.notification.dto.NotificationRequests.Preferences;
import com.studyflow.notification.vo.NotificationViews.*;

public interface PreferenceService {
  Settings get(long user);
  Settings save(long user,Preferences input);
  Channels channels(long user);
  String test(long user,String channel);
  String testState(long user,String id);
}
