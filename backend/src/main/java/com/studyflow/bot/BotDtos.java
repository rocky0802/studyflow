package com.studyflow.bot;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class BotDtos {
  private BotDtos() {}
  public record Create(@NotBlank @Size(max=80) String name, @Size(max=500) String description,
      @NotBlank String protocol, String appId, String appSecret, String environment, String connectionType,
      String apiUrl, String wsUrl, String accessToken, String modelId, String systemPrompt,
      Boolean privateChatEnabled, Boolean groupChatEnabled, Boolean mentionRequired, Integer contextMessages,
      List<String> capabilities) {}
  public record Patch(@Size(max=80) String name, @Size(max=500) String description, String modelId,
      String systemPrompt, Boolean privateChatEnabled, Boolean groupChatEnabled, Boolean mentionRequired,
      Boolean contextEnabled, Integer contextMaxMessages) {}
  public record Config(String appId, String appSecret, String accessToken, String endpoint, String connectionMode,
      String externalBotId) {}
  public record Capability(String code, boolean enabled, String status) {}
  public record Status(String status, String desiredState, String message, Instant startedAt, Instant lastHeartbeatAt) {}
  public record BotView(String id, String name, String description, String protocol, String botCode, String status,
      String modelId, List<String> capabilities, boolean privateChatEnabled, boolean groupChatEnabled,
      boolean mentionRequired, Instant startedAt, Instant lastHeartbeatAt, Instant createdAt, Instant updatedAt) {}
  public record Statistics(long totalBots, long onlineBots, long todayMessages, Long averageResponseMs) {}
  public record BotStatistics(long messageCount, long successfulMessages, long failedMessages,
      long totalInputTokens, long totalOutputTokens, Long averageResponseMs) {}
  public record MessageView(String id, String botId, String direction, String chatType, String content,
      String status, String modelId, Long responseTimeMs, Instant createdAt) {}
  public record LogView(String id, String botId, String level, String category, String message, Instant createdAt) {}
  public record WebhookResult(String status, String messageId, String reply) {}
}
