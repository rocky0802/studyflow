package com.studyflow.notification;

import com.studyflow.notification.dto.NotificationRequests.Filter;
import com.studyflow.notification.vo.NotificationViews.*;
import java.time.Instant;
import java.util.*;

public interface NotificationService {
  record Event(String id,String title,Instant createdAt) {}
  enum Operation { READ, UNREAD, DELETE, DELETE_READ, DELETE_ALL, READ_ALL }
  List<Event> events(long user);
  Page list(long user,Filter filter);
  Summary summary(long user);
  Item detail(long user,String id);
  void change(long user,Operation operation,List<String> ids);
}
