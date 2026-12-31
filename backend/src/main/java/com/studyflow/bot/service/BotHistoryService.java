package com.studyflow.bot.service;

import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.entity.BotRecord.Message;
import java.util.List;

public interface BotHistoryService {
  HistoryPage<?> page(long user, History kind, Filter filter, int page, int size);
  MessageView detail(long user, String id);
  Deleted delete(long user, History kind, List<String> ids);
  Deleted clear(long user, History kind, Clear command);
  Statistics statistics(long user);
  BotStatistics statistics(long user, String botId);
  boolean receive(Message message);
  boolean processing(Message message);
  void finish(Message message, MessageState state, String error, Long latency, String reply);
  void recover();
}
