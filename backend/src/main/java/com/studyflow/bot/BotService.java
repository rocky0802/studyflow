package com.studyflow.bot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.bot.BotDtos.*;
import com.studyflow.common.ApiException;
import com.studyflow.model.client.AiModelClient;
import com.studyflow.model.client.CallControl;
import com.studyflow.model.service.ModelService;
import com.studyflow.model.service.SecretCipher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Service
public class BotService {
  private final BotRepository repo;
  private final ModelService models;
  private final SecretCipher cipher;
  private final BotEndpointPolicy endpoints;
  private final BotRuntimeManager runtime;
  private final ObjectMapper json;
  public BotService(BotRepository repo, ModelService models, SecretCipher cipher, BotEndpointPolicy endpoints, BotRuntimeManager runtime, ObjectMapper json) { this.repo=repo;this.models=models;this.cipher=cipher;this.endpoints=endpoints;this.runtime=runtime;this.json=json; }
  public List<BotView> list(long user){return repo.list(user);} public BotView get(long user,String id){return repo.get(user,id);}
  @Transactional public BotView create(long user,Create p){ if(!List.of("qq-official","onebot11","QQ_OFFICIAL","ONEBOT_11").contains(p.protocol()))throw ApiException.invalid("不支持的机器人协议"); if(p.modelId()!=null&&!p.modelId().isBlank())models.available(user,p.modelId()); String id=UUID.randomUUID().toString();repo.insert(user,id,"bot-"+UUID.randomUUID().toString().replace("-","").substring(0,16),p,"UNCONFIGURED"); saveConnection(user,id,p); if(p.capabilities()!=null) repo.saveCapabilities(user,id,p.capabilities().stream().map(c->new Capability(c,true,"AVAILABLE")).toList()); return get(user,id); }
  public BotView update(long user,String id,Patch p){if(p.modelId()!=null&&!p.modelId().isBlank())models.available(user,p.modelId());repo.update(user,id,p);return get(user,id);} public void remove(long user,String id){runtime.stop(user,id);repo.remove(user,id);}
  public Status start(long user,String id){return runtime.start(user,id);} public Status stop(long user,String id){return runtime.stop(user,id);} public Status restart(long user,String id){runtime.stop(user,id);return runtime.start(user,id);} public Status status(long user,String id){BotView b=get(user,id);return new Status(b.status(),"RUNNING".equals(b.status())?"RUNNING":"STOPPED",null,b.startedAt(),b.lastHeartbeatAt());}
  public Status test(long user,String id){BotView b=get(user,id); if("QQ_OFFICIAL".equals(b.protocol()))throw new ApiException(501,"QQ_OFFICIAL_ADAPTER_UNAVAILABLE","QQ 官方机器人回调适配器尚未配置，未执行连接测试"); var c=repo.connection(user,id); if(c.endpoint()==null||c.endpoint().isBlank())throw ApiException.invalid("请先配置 OneBot HTTP API 地址"); return runtime.test(user,id,c.endpoint(),repo.secret(id,"access_token_encrypted"));}
  public List<Capability> capabilities(long user,String id){return repo.capabilities(user,id);} public void saveCapabilities(long user,String id,List<Capability> c){repo.saveCapabilities(user,id,c);}
  public Statistics statistics(long user){return repo.statistics(user);} public BotStatistics statistics(long user,String id){return repo.statistics(user,id);} public List<MessageView> messages(long user,String id){return repo.messages(user,id);} public List<MessageView> messages(long user){return repo.allMessages(user);} public List<LogView> logs(long user,String id){return repo.logs(user,id);} public List<LogView> logs(long user){return repo.allLogs(user);}
  public Config config(long user,String id){return repo.connection(user,id);} public void saveConfig(long user,String id,Config c){get(user,id); if(c.endpoint()!=null&&!c.endpoint().isBlank())endpoints.validate(c.endpoint()); repo.connection(id,c,c.appSecret()==null?null:cipher.encrypt(c.appSecret(),user+":"+id),c.accessToken()==null?null:cipher.encrypt(c.accessToken(),user+":"+id));}
  private void saveConnection(long user,String id,Create p){String endpoint="onebot11".equalsIgnoreCase(p.protocol())?first(p.apiUrl(),p.wsUrl()):null; if(endpoint!=null)endpoints.validate(endpoint); saveConfig(user,id,new Config(p.appId(),p.appSecret(),p.accessToken(),endpoint,p.connectionType(),null));}
  private static String first(String a,String b){return a!=null&&!a.isBlank()?a:b;}

  public WebhookResult handleOneBotEvent(String id, String authorization, JsonNode event) {
    long user = repo.owner(id);
    BotView bot = repo.get(user, id);
    if (!"onebot11".equals(bot.protocol())) throw new ApiException(501, "QQ_OFFICIAL_ADAPTER_UNAVAILABLE", "该机器人不是 OneBot 11 协议");
    String encryptedToken = repo.secret(id, "access_token_encrypted");
    String expected = encryptedToken == null ? "" : cipher.decrypt(encryptedToken, user + ":" + id);
    if (expected.isBlank()) throw new ApiException(401, "BOT_WEBHOOK_UNAUTHORIZED", "OneBot 回调必须先配置 Access Token");
    String supplied = authorization == null ? "" : authorization.replaceFirst("(?i)^Bearer\\s+", "").trim();
    if (!expected.isBlank() && !java.security.MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
      throw new ApiException(401, "BOT_WEBHOOK_UNAUTHORIZED", "OneBot 回调认证失败");
    }
    if (!"message".equals(event.path("post_type").asText()) || !event.has("message_type")) return new WebhookResult("ignored", null, "非消息事件");
    String externalId = event.path("message_id").isMissingNode() ? null : event.path("message_id").asText();
    if (repo.hasExternalMessage(id, externalId)) return new WebhookResult("duplicate", externalId, "重复消息已忽略");
    String chatType = event.path("message_type").asText();
    if (!("private".equals(chatType) || "group".equals(chatType))) return new WebhookResult("ignored", externalId, "不支持的消息类型");
    if ("private".equals(chatType) && !bot.privateChatEnabled()) return new WebhookResult("ignored", externalId, "机器人已关闭私聊响应");
    if ("group".equals(chatType) && !bot.groupChatEnabled()) return new WebhookResult("ignored", externalId, "机器人已关闭群聊响应");
    String content = event.hasNonNull("raw_message") ? event.path("raw_message").asText() : event.path("message").asText();
    String senderId = event.path("user_id").asText("");
    String groupId = event.path("group_id").asText("");
    repo.message(id, externalId, senderId, groupId, "incoming", chatType, content, "RECEIVED", bot.modelId(), null, null);
    if ("group".equals(chatType) && bot.mentionRequired() && !mentioned(event)) return new WebhookResult("ignored", externalId, "群聊消息未 @ 机器人");
    if (!"running".equals(bot.status())) return new WebhookResult("ignored", externalId, "机器人当前未运行");
    if (bot.modelId() == null || bot.modelId().isBlank()) return new WebhookResult("failed", externalId, "机器人尚未绑定可用模型");
    long started = System.currentTimeMillis();
    try {
      var model = models.available(user, bot.modelId());
      var provider = models.provider(user, model.providerId());
      int output = model.maxOutputTokens() == null ? 1024 : Math.min(model.maxOutputTokens(), 2048);
      var input = new AiModelClient.ChatInput(model.modelId(), List.of(
          new AiModelClient.Turn("system", repo.systemPrompt(id) == null ? "" : repo.systemPrompt(id)),
          new AiModelClient.Turn("user", content)), model.temperature(), model.topP(), output);
      var answer = models.client(provider).chat(provider, input, new CallControl());
      sendOneBot(id, user, chatType, senderId, groupId, answer.content());
      repo.message(id, null, senderId, groupId, "outgoing", chatType, answer.content(), "SENT", model.id(), System.currentTimeMillis() - started, null);
      repo.log(id, "INFO", "MESSAGE_SENT", "OneBot 消息已处理并发送");
      return new WebhookResult("sent", externalId, answer.content());
    } catch (ApiException e) {
      repo.message(id, externalId, senderId, groupId, "outgoing", chatType, "", "FAILED", bot.modelId(), System.currentTimeMillis() - started, e.code());
      repo.log(id, "ERROR", "MESSAGE_FAILED", e.getMessage());
      throw e;
    } catch (Exception e) {
      repo.message(id, externalId, senderId, groupId, "outgoing", chatType, "", "FAILED", bot.modelId(), System.currentTimeMillis() - started, "BOT_REPLY_FAILED");
      repo.log(id, "ERROR", "MESSAGE_FAILED", "OneBot 回复处理失败");
      throw new ApiException(502, "BOT_REPLY_FAILED", "机器人回复暂时失败，请稍后重试");
    }
  }

  private void sendOneBot(String id, long user, String chatType, String userId, String groupId, String message) {
    var config = repo.connection(user, id);
    URI base = endpoints.validate(config.endpoint());
    String path = base.getPath() == null ? "" : base.getPath().replaceAll("/+$", "");
    String action = "group".equals(chatType) ? "send_group_msg" : "send_private_msg";
    URI uri = URI.create(base.getScheme() + "://" + base.getRawAuthority() + path + "/" + action);
    String payload;
    try {
      var body = new java.util.LinkedHashMap<String, Object>();
      body.put("message", message);
      body.put("group".equals(chatType) ? "group_id" : "user_id", Long.parseLong("group".equals(chatType) ? groupId : userId));
      payload = json.writeValueAsString(body);
    } catch (Exception e) {
      throw new ApiException(502, "BOT_REPLY_FAILED", "机器人回复内容无法编码");
    }
    var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(payload));
    String token = repo.secret(id, "access_token_encrypted");
    if (token != null && !token.isBlank()) request.header("Authorization", "Bearer " + cipher.decrypt(token, user + ":" + id));
    try {
      var response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build().send(request.build(), HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() < 200 || response.statusCode() >= 300) throw new ApiException(502, "BOT_UPSTREAM_ERROR", "OneBot 消息发送失败");
    } catch (ApiException e) { throw e; } catch (Exception e) { throw new ApiException(502, "BOT_UPSTREAM_ERROR", "OneBot 消息发送失败"); }
  }
  private static String encode(String value) { return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8); }
  private static boolean mentioned(JsonNode event) { String raw = event.path("raw_message").asText(""); return raw.contains("[CQ:at,") || raw.contains("@" + event.path("self_id").asText()); }
}
