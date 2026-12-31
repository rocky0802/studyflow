package com.studyflow.bot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import org.springframework.stereotype.Service;

import java.net.URI;
import com.studyflow.common.LazyHttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** QQ official app access tokens are isolated by bot and refreshed before expiry. */
@Service
public class QqBotTokenService {
  private record CachedToken(String value, Instant expiresAt) {}
  public record TokenResult(String token, long expiresInSeconds, long latencyMs) {}
  private final ConcurrentHashMap<String, CachedToken> cache = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();
  private final LazyHttpClient http = new LazyHttpClient(Duration.ofSeconds(5));
  private final ObjectMapper json;

  public QqBotTokenService(ObjectMapper json) { this.json = json; }

  public TokenResult fetch(String appId, String appSecret, String environment) {
    if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank())
      throw new ApiException(400, "BOT_CREDENTIALS_REQUIRED", "请填写 QQ App ID 和 App Secret");
    long started = System.nanoTime();
    try {
      String payload = json.writeValueAsString(java.util.Map.of("appId", appId, "clientSecret", appSecret));
      var request = HttpRequest.newBuilder(URI.create("https://bots.qq.com/app/getAppAccessToken"))
          .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
      var response = http.get().send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 401 || response.statusCode() == 403)
        throw new ApiException(401, "BOT_CREDENTIALS_INVALID", "QQ App ID 或 App Secret 无效");
      if (response.statusCode() == 429)
        throw new ApiException(429, "BOT_RATE_LIMITED", "QQ 官方服务触发限流，请稍后重试");
      if (response.statusCode() < 200 || response.statusCode() >= 300)
        throw new ApiException(502, "BOT_UPSTREAM_ERROR", "QQ 官方鉴权服务暂时不可用");
      JsonNode body = json.readTree(response.body());
      String token = body.path("access_token").asText("");
      long expires = body.path("expires_in").asLong(0);
      if (token.isBlank() || expires <= 0)
        throw new ApiException(401, "BOT_CREDENTIALS_INVALID", "QQ 官方服务未接受该应用凭证");
      return new TokenResult(token, expires, Duration.ofNanos(System.nanoTime() - started).toMillis());
    } catch (ApiException e) { throw e; }
    catch (java.net.http.HttpTimeoutException e) { throw new ApiException(504, "BOT_REQUEST_TIMEOUT", "连接 QQ 官方服务超时",e); }
    catch (Exception e) { throw new ApiException(502, "BOT_NETWORK_ERROR", "无法连接 QQ 官方鉴权服务",e); }
  }

  public String get(String botId, String appId, String appSecret, String environment) {
    CachedToken current = cache.get(botId);
    if (current != null && current.expiresAt().isAfter(Instant.now().plusSeconds(60))) return current.value();
    Object lock = locks.computeIfAbsent(botId, ignored -> new Object());
    synchronized (lock) {
      current = cache.get(botId);
      if (current != null && current.expiresAt().isAfter(Instant.now().plusSeconds(60))) return current.value();
      TokenResult fetched = fetch(appId, appSecret, environment);
      cache.put(botId, new CachedToken(fetched.token(), Instant.now().plusSeconds(fetched.expiresInSeconds())));
      return fetched.token();
    }
  }
  public void invalidate(String botId) { cache.remove(botId); }
}
