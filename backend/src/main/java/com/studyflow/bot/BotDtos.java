package com.studyflow.bot;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;

public final class BotDtos {
  private BotDtos() {}
  public record Create(@NotBlank @Size(max=80) String name, @Size(max=500) String description,
      @NotBlank String protocol, String appId, String appSecret, String environment, String connectionType,
      String apiUrl, String wsUrl, String accessToken, String modelId, String systemPrompt,
      Boolean privateChatEnabled, Boolean groupChatEnabled, Boolean mentionRequired, Integer contextMessages,
      Integer maxReplyLength, String replyLanguage, List<String> capabilities, String signaturePublicKey) {}
  public record Patch(@Size(max=80) String name, @Size(max=500) String description, String modelId,
      String systemPrompt, Boolean privateChatEnabled, Boolean groupChatEnabled, Boolean mentionRequired,
      Boolean contextEnabled, Integer contextMaxMessages, Integer maxReplyLength, String replyLanguage) {}
  public record Config(String appId, String appSecret, String accessToken, String endpoint, String connectionMode,
      String externalBotId, String environment, String callbackUrl, String authStatus, String callbackStatus,
      String signaturePublicKey) {}
  public record ConnectionTest(String appId, String appSecret, String environment, String endpoint, String accessToken) {}
  public record ConnectionTestResult(boolean success, String status, String message, long latencyMs) {}
  public record CallbackAddress(String configured, String url, String status) {}
  public record Capability(String code, boolean enabled, String status) {}
  public record Status(String status, String desiredState, String message, Instant startedAt, Instant lastHeartbeatAt) {}
  public record BotView(String id, String name, String description, String protocol, String botCode, String status,
      String modelId, List<String> capabilities, boolean privateChatEnabled, boolean groupChatEnabled,
      boolean mentionRequired, Instant startedAt, Instant lastHeartbeatAt, Instant createdAt, Instant updatedAt,
      String desiredState, String statusReason) {
    BotView live(String state, Instant start, Instant ack, String reason) {
      return new BotView(id,name,description,protocol,botCode,state,modelId,capabilities,privateChatEnabled,
          groupChatEnabled,mentionRequired,start,ack,createdAt,updatedAt,desiredState,reason);
    }
  }
  public record Statistics(long totalBots, long onlineBots, long todayMessages, Long averageResponseMs,
      long todayReceived, long todaySent, long messageCount) {}
  public record BotStatistics(long messageCount, long successfulMessages, long failedMessages,
      long totalInputTokens, long totalOutputTokens, Long averageResponseMs) {}
  public record MessageView(String id, String botId, String direction, String chatType, String content,
      String status, String modelId, Long responseTimeMs, Instant createdAt, String senderDisplayName,
      String errorCode, Instant eventAt, String reply) {}
  public record LogView(String id, String botId, String level, String category, String message, Instant createdAt) {}
  public enum History { messages, logs }
  public enum Scope { ALL, BOT, FILTERED }
  public enum MessageState { RECEIVED, PROCESSING, SUCCESS, FAILED, IGNORED, SENT }
  public record Filter(@Size(max=36) String botId, @Size(max=100) String keyword, String source,
      String direction, String status, String level, @Size(max=40) String category) {
    public static Filter bot(String id) { return new Filter(id,null,null,null,null,null,null); }
  }
  public record HistoryPage<T>(List<T> items,long total,int page,int pageSize,Instant before,List<String> categories) {}
  public record BatchDelete(@NotNull @Size(min=1,max=100) List<@NotBlank @Size(max=36) String> ids) {}
  public record Clear(@NotNull Scope scope, @NotNull Instant before, @Valid Filter filter) {}
  public record Deleted(int deletedCount) {}
  public record WebhookResult(String status, String messageId, String reply) {}
}
