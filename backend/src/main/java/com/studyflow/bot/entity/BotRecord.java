package com.studyflow.bot.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public abstract class BotRecord {
  @TableId(type=IdType.INPUT) public String id = UUID.randomUUID().toString();
  public String botId;
  public Instant createdAt;
  @TableField(exist=false) public BigDecimal createdSeconds;
  public Instant created() { return createdSeconds == null ? createdAt : Instant.ofEpochMilli(createdSeconds.movePointRight(3).longValue()); }

  @TableName("studyflow_bot_logs")
  public static class Log extends BotRecord {
    public String level, eventType, message;
  }

  @TableName("studyflow_bot_messages")
  public static class Message extends BotRecord {
    public String externalMessageId, externalSenderId, externalGroupId, senderName, direction, chatType, content;
    public String messageStatus, modelId, errorCode, replyToId;
    public Long latencyMs;
    public Instant completedAt, eventAt;
    @TableField(exist=false) public BigDecimal eventSeconds;
    public Instant eventTime() { return eventSeconds == null ? eventAt : Instant.ofEpochMilli(eventSeconds.movePointRight(3).longValue()); }
    public String getBotId() { return botId; }
    public String getId() { return id; }
    public String getMessageStatus() { return messageStatus; }
    public String getModelId() { return modelId; }
    public String getReplyToId() { return replyToId; }
    public String getDirection() { return direction; }
    public Long getLatencyMs() { return latencyMs; }
    public String getErrorCode() { return errorCode; }
  }

  @TableName("studyflow_bot_events")
  public static class Receipt {
    @TableId(type=IdType.INPUT) public String id = UUID.randomUUID().toString();
    public String botId, externalEventId, eventType;
  }
}
