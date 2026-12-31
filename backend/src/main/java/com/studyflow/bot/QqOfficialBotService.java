package com.studyflow.bot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.bot.BotDtos.ConnectionTestResult;
import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.model.service.SecretCipher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import com.studyflow.common.LazyHttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

@Service
public class QqOfficialBotService {
  private final BotRepository repo;
  private final SecretCipher cipher;
  private final QqBotTokenService tokens;
  private final ObjectMapper json;
  private final String publicBaseUrl;
  private final Map<String,Instant> limitedUntil = new ConcurrentHashMap<>();
  private final LazyHttpClient http = new LazyHttpClient(Duration.ofSeconds(5));

  public QqOfficialBotService(BotRepository repo, SecretCipher cipher, QqBotTokenService tokens, ObjectMapper json,
      @Value("${studyflow.public-base-url:}") String publicBaseUrl) {
    this.repo = repo; this.cipher = cipher; this.tokens = tokens; this.json = json; this.publicBaseUrl = publicBaseUrl;
  }

  public ConnectionTestResult test(String appId, String appSecret, String environment) {
    long started = System.currentTimeMillis();
    QqBotTokenService.TokenResult token = tokens.fetch(appId, appSecret, environment);
    try {
      gatewayUrl(token.token(), environment);
      return new ConnectionTestResult(true, "AUTHENTICATED", "QQ 官方凭证验证成功，启动时将连接 QQ 官方网关", System.currentTimeMillis() - started);
    } catch (ApiException e) { throw e; }
    catch (Exception e) { throw new ApiException(502, "BOT_NETWORK_ERROR", "无法连接 QQ 官方机器人服务",e); }
  }

  public String callbackUrl(String botId, long userId) {
    if (publicBaseUrl == null || publicBaseUrl.isBlank()) return null;
    String key = repo.callbackKey(botId);
    if (key == null || key.isBlank()) return null;
    return publicBaseUrl.replaceAll("/+$", "") + "/api/qq-bot/callback/" + key;
  }

  public String tokenFor(String botId, long userId) {
    BotDtos.Config config = repo.connection(userId, botId);
    String encrypted = repo.secret(botId, "app_secret_encrypted");
    String secret = cipher.decrypt(encrypted, userId + ":" + botId);
    return tokens.get(botId, config.appId(), secret, config.environment());
  }

  public String gatewayUrl(String accessToken, String environment) {
    try {
      var request = HttpRequest.newBuilder(URI.create(apiBase(environment) + "/gateway"))
          .timeout(Duration.ofSeconds(10)).header("Authorization", "QQBot " + accessToken).GET().build();
      var response = http.get().send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() == 403)
        throw new ApiException(502, "BOT_GATEWAY_FORBIDDEN", "QQ 官方拒绝访问网关，请检查应用权限及运行环境（HTTP 403）");
      if (response.statusCode() == 401)
        throw new ApiException(401, "BOT_TOKEN_EXPIRED", "QQ 官方 Token 已失效，请重新测试凭证");
      if (response.statusCode() == 429)
        throw new ApiException(429, "BOT_RATE_LIMITED", "QQ 官方网关接口触发限流，请稍后重试");
      if (response.statusCode() < 200 || response.statusCode() >= 300)
        throw new ApiException(502, "BOT_GATEWAY_UNAVAILABLE", "无法获取 QQ 官方 WebSocket 网关地址");
      String url = json.readTree(response.body()).path("url").asText("");
      if (url.isBlank()) throw new ApiException(502, "BOT_GATEWAY_UNAVAILABLE", "QQ 官方网关未返回连接地址");
      return url;
    } catch (ApiException e) { throw e; }
    catch (java.net.http.HttpTimeoutException e) { throw new ApiException(504, "BOT_REQUEST_TIMEOUT", "获取 QQ 官方网关地址超时",e); }
    catch (Exception e) { throw new ApiException(502, "BOT_GATEWAY_UNAVAILABLE", "无法连接 QQ 官方网关接口",e); }
  }

  public void invalidateToken(String botId) { tokens.invalidate(botId); }

  public void send(String botId, long userId, String chatType, String targetId, String eventType, String sourceId, String content) {
    if (content == null || content.isBlank() || targetId==null || !targetId.matches("[A-Za-z0-9_-]{1,255}"))
      throw ApiException.invalid("QQ 消息内容或目标无效");
    String path = "group".equals(chatType) ? "/v2/groups/" + targetId + "/messages" : "/v2/users/" + targetId + "/messages";
    try {
      var config=repo.connection(userId,botId);
      String scope=config.environment()+":"+config.appId();
      if(limitedUntil.computeIfPresent(scope,(k,end)->end.isAfter(Instant.now())?end:null)!=null)
        throw new ApiException(429,"BOT_RATE_LIMITED","QQ 官方消息接口限流中，请稍后再试");
      Map<String, Object> payload = new java.util.LinkedHashMap<>();
      payload.put("content", content);
      payload.put("msg_type", 0);
      if (sourceId != null && !sourceId.isBlank()) {
        if ("C2C_MSG_RECEIVE".equals(eventType) || "GROUP_MSG_RECEIVE".equals(eventType)) {
          payload.put("event_id", sourceId);
        } else {
          payload.put("msg_id", sourceId);
          payload.put("msg_seq", 1);
        }
      }
      String body = json.writeValueAsString(payload);
      var request = HttpRequest.newBuilder(URI.create(apiBase(config.environment()) + path))
          .timeout(Duration.ofSeconds(10)).header("Authorization", "QQBot " + tokenFor(botId, userId))
          .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
      var response = http.get().send(request, HttpResponse.BodyHandlers.ofString());
      if (response.statusCode()==401) tokens.invalidate(botId);
      if (response.statusCode()==429) {
        var end=retryAfter(response.headers().firstValue("Retry-After").orElse(""),Instant.now());
        limitedUntil.merge(scope,end,(a,b)->a.isAfter(b)?a:b);
      }
      JsonNode receipt=null;
      try { receipt=json.reader().with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(response.body()); }
      catch(java.io.IOException ignored) { /* HTTP rejection may have a non-JSON body. */ }
      requireAccepted(response.statusCode(),receipt,sourceId==null);
      Events.info("bot","send_accepted","botId",botId,"userId",userId);
    } catch (ApiException e) { Events.info("bot","send_rejected","botId",botId,"code",e.code());throw e; }
    catch (Exception e) {
      if(e instanceof InterruptedException) Thread.currentThread().interrupt();
      Events.info("bot","send_unconfirmed","botId",botId,"reason",e.getClass().getSimpleName());
      if (e instanceof java.net.http.HttpTimeoutException)
        throw new ApiException(504, "BOT_SEND_TIMEOUT", "QQ 官方消息发送超时，结果未知，请核实后再试");
      throw new ApiException(502, "BOT_SEND_UNCONFIRMED", "未能确认 QQ 发送结果，请核实后再试");
    }
  }

  static Instant retryAfter(String header,Instant now) {
    String value=header.strip();
    try {
      if(value.matches("[0-9]{1,12}"))return now.plusSeconds(Long.parseLong(value));
      return ZonedDateTime.parse(value,DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
    } catch(java.time.DateTimeException invalid) {
      return now.plusSeconds(60); // Local backoff when the server supplies no usable delay.
    }
  }

  static void requireAccepted(int status,JsonNode result,boolean proactive) {
    String code=null;
    boolean malformed=result==null||!result.isObject();
    if(!malformed) for(String field:java.util.List.of("code","err_code")) {
      if(!result.has(field))continue;
      String value=result.path(field).asText("");
      if(!value.matches("-?[0-9]{1,10}"))malformed=true;
      else if(!value.equals("0"))code=value;
    }
    String details="（HTTP "+status+(code==null?"":"，QQ 错误码 "+code)+"）";
    if(status==401)throw new ApiException(502,"BOT_TOKEN_EXPIRED","QQ 官方访问凭证已失效"+details);
    if(status==403)throw new ApiException(502,"BOT_SEND_FORBIDDEN",(proactive?"QQ 官方拒绝主动发送，请检查主动消息权限和会话限制":"QQ 官方拒绝回复，请检查权限及消息有效期")+details);
    if(status==429)throw new ApiException(429,"BOT_RATE_LIMITED","QQ 官方消息接口触发限流"+details);
    if(code!=null)throw new ApiException(502,"QQ_API_"+code,"QQ 官方消息发送失败"+details);
    if(status<200 || status>=300)throw new ApiException(502,"BOT_SEND_FAILED","QQ 官方消息发送失败"+details);
    if(malformed || !result.path("id").isTextual() || result.path("id").textValue().isBlank())
      throw new ApiException(502,"BOT_SEND_UNCONFIRMED","QQ 未返回有效的消息回执，发送结果未知，请核实后再试");
  }

  public JsonNode json(String body) {
    try { return json.readTree(body); } catch (Exception e) { throw ApiException.invalid("QQ 回调内容不是有效 JSON",e); }
  }

  private static final String API_BASE = "https://api.sgroup.qq.com";

  private static String apiBase(String environment) {
    return "sandbox".equalsIgnoreCase(environment) ? "https://sandbox.api.sgroup.qq.com" : API_BASE;
  }

  public String challengeSignature(String botId, long userId, String timestamp, String plainToken) {
    String encrypted = repo.secret(botId, "app_secret_encrypted");
    String secret = cipher.decrypt(encrypted, userId + ":" + botId);
    try {
      byte[] seed = secret.getBytes(StandardCharsets.UTF_8);
      if (seed.length != 32) throw new IllegalArgumentException("QQ App Secret must be 32 bytes for Ed25519 callback validation");
      byte[] prefix = Base64.getDecoder().decode("MC4CAQAwBQYDK2VwBCIEIA==");
      byte[] pkcs8 = new byte[prefix.length + seed.length];
      System.arraycopy(prefix, 0, pkcs8, 0, prefix.length); System.arraycopy(seed, 0, pkcs8, prefix.length, seed.length);
      PrivateKey key = KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
      Signature signer = Signature.getInstance("Ed25519"); signer.initSign(key); signer.update((timestamp + plainToken).getBytes(StandardCharsets.UTF_8));
      return Base64.getEncoder().encodeToString(signer.sign());
    } catch (Exception e) { throw new ApiException(503, "BOT_SIGNATURE_UNAVAILABLE", "无法生成 QQ 回调验证签名，请检查 App Secret 配置",e); }
  }
}
