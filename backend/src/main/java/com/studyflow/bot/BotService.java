package com.studyflow.bot;
import com.studyflow.logging.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.entity.BotRecord.Message;
import com.studyflow.bot.service.BotHistoryService;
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
import java.time.Instant;
import java.time.OffsetDateTime;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.Base64;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;

@Service
public class BotService {
  private final BotRepository repo;
  private final ModelService models;
  private final SecretCipher cipher;
  private final BotEndpointPolicy endpoints;
  private final BotRuntimeManager runtime;
  private final ObjectMapper json; private final QqOfficialBotService official;
  private final ExecutorService callbackExecutor = new ThreadPoolExecutor(2, 4, 30, java.util.concurrent.TimeUnit.SECONDS, new ArrayBlockingQueue<>(100), runnable -> { Thread t = new Thread(runnable, "qq-bot-callback"); t.setDaemon(true); return t; });
  private final BotHistoryService history;
  private final QqBindingService bindings;
  public BotService(BotRepository repo, ModelService models, SecretCipher cipher, BotEndpointPolicy endpoints, BotRuntimeManager runtime, ObjectMapper json, QqOfficialBotService official, BotHistoryService history, QqBindingService bindings) { this.repo=repo;this.models=models;this.cipher=cipher;this.endpoints=endpoints;this.runtime=runtime;this.json=json;this.official=official;this.history=history;this.bindings=bindings; }
  private final java.util.concurrent.ScheduledExecutorService recovery = java.util.concurrent.Executors.newScheduledThreadPool(2,
      task -> { Thread t=new Thread(task,"qq-bot-restore");t.setDaemon(true);return t; });
  @jakarta.annotation.PreDestroy public void shutdown() { recovery.shutdownNow(); callbackExecutor.shutdownNow(); }
  public List<BotView> list(long user){return runtime.list(user);}
  public BotView get(long user,String id){return runtime.live(user,repo.get(user,id));}
  @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
  public void restore(org.springframework.boot.context.event.ApplicationReadyEvent event){
    if(!event.getApplicationContext().getEnvironment().getProperty("spring.datasource.url","").startsWith("jdbc:mysql:")) return;
    recovery.execute(Trace.independent(()->{
      for(String id:repo.enabledOfficial()) recovery.execute(Trace.independent(()->restoreBot(id,0)));
    }));
  }
  private void restoreBot(String id,int attempt){
    try {
      synchronized(runtime.lock(id)) {
        long owner=repo.owner(id);
        var bot=repo.get(owner,id);
        if(!recovery.isShutdown()&&"RUNNING".equals(bot.desiredState())&&"qq-official".equals(bot.protocol()))start(owner,id);
      }
    } catch(RuntimeException ex){
      Events.warn("bot","restore_failed",ex,"botId",id,"attempt",attempt+1);
      if(attempt<2 && !recovery.isShutdown() && ex instanceof ApiException failure && java.util.Set.of(
          "BOT_GATEWAY_TIMEOUT","BOT_GATEWAY_CONNECT_FAILED","BOT_GATEWAY_UNAVAILABLE","BOT_NETWORK_ERROR","BOT_REQUEST_TIMEOUT").contains(failure.code()))
        recovery.schedule(Trace.independent(()->restoreBot(id,attempt+1)),attempt==0?10:60,java.util.concurrent.TimeUnit.SECONDS);
    }
  }
  @Transactional public BotView create(long user,Create p){ if(!List.of("qq-official","onebot11","QQ_OFFICIAL","ONEBOT_11").contains(p.protocol()))throw ApiException.invalid("不支持的机器人协议"); if(p.modelId()!=null&&!p.modelId().isBlank())models.available(user,p.modelId()); String id=UUID.randomUUID().toString();repo.insert(user,id,"bot-"+UUID.randomUUID().toString().replace("-","").substring(0,16),p,"UNCONFIGURED"); saveConnection(user,id,p); if(p.capabilities()!=null) repo.saveCapabilities(user,id,p.capabilities().stream().map(c->new Capability(c,true,"AVAILABLE")).toList()); return get(user,id); }
  public BotView update(long user,String id,Patch p){if(p.modelId()!=null&&!p.modelId().isBlank())models.available(user,p.modelId());repo.update(user,id,p);return get(user,id);} public void remove(long user,String id){runtime.stop(user,id);repo.remove(user,id);}
  public Status start(long user,String id){
    return runtime.start(user,id,event->acceptOfficial(id,user,event.type(),event.data()));
  }
  public Status stop(long user,String id){return runtime.stop(user,id);} public Status restart(long user,String id){runtime.stop(user,id);return start(user,id);} public Status status(long user,String id){BotView b=get(user,id);return new Status(b.status(),b.desiredState(),b.statusReason(),b.startedAt(),b.lastHeartbeatAt());}
  public Status test(long user,String id){BotView b=get(user,id); if("qq-official".equals(b.protocol())) { var c=repo.connection(user,id); try { var result=official.test(c.appId(),cipher.decrypt(repo.secret(id,"app_secret_encrypted"),user+":"+id),c.environment()); repo.authStatus(id,"AUTHENTICATED",null,null); repo.log(id,"INFO","CREDENTIALS_VERIFIED",result.message()); return new Status("READY","STOPPED",result.message(),b.startedAt(),b.lastHeartbeatAt()); } catch (ApiException e) { repo.authStatus(id,"FAILED",e.code(),e.getMessage()); repo.log(id,"ERROR","CREDENTIALS_FAILED",e.getMessage()); throw e; } } var c=repo.connection(user,id); if(c.endpoint()==null||c.endpoint().isBlank())throw ApiException.invalid("请先配置 OneBot HTTP API 地址"); return runtime.test(user,id,c.endpoint(),repo.secret(id,"access_token_encrypted"));}
  public List<Capability> capabilities(long user,String id){return repo.capabilities(user,id);} public void saveCapabilities(long user,String id,List<Capability> c){repo.saveCapabilities(user,id,c);}
  public Config config(long user,String id){ Config c=repo.connection(user,id); return new Config(c.appId(),null,null,c.endpoint(),c.connectionMode(),c.externalBotId(),c.environment(),official.callbackUrl(id,user),c.authStatus(),c.callbackStatus(),c.signaturePublicKey()); }
  public ConnectionTestResult testCredentials(ConnectionTest c){ if(c==null) throw ApiException.invalid("缺少连接凭证"); return official.test(c.appId(),c.appSecret(),c.environment()); }
  public void saveConfig(long user,String id,Config c){
    synchronized(runtime.lock(id)){
      var bot=get(user,id);
      if(c.endpoint()!=null&&!c.endpoint().isBlank())endpoints.validate(c.endpoint());
      if("RUNNING".equals(bot.desiredState()))runtime.stop(user,id);
      official.invalidateToken(id);
      repo.connection(id,c,c.appSecret()==null?null:cipher.encrypt(c.appSecret(),user+":"+id),c.accessToken()==null?null:cipher.encrypt(c.accessToken(),user+":"+id));
    }
  }
  private void saveConnection(long user,String id,Create p){String endpoint="onebot11".equalsIgnoreCase(p.protocol().replace("_",""))?first(p.apiUrl(),p.wsUrl()):null; if(endpoint!=null)endpoints.validate(endpoint); saveConfig(user,id,new Config(p.appId(),p.appSecret(),p.accessToken(),endpoint,p.connectionType(),null,p.environment(),null,"NOT_VERIFIED","NOT_CONFIGURED",p.signaturePublicKey()));}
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
    String externalId = identifier(event.path("message_id"));
    if (externalId.isEmpty()) return new WebhookResult("ignored",null,"缺少消息标识");
    String chatType = event.path("message_type").asText();
    if (!("private".equals(chatType) || "group".equals(chatType))) return new WebhookResult("ignored", externalId, "不支持的消息类型");
    Message m=new Message(); m.botId=id; m.externalMessageId=externalId; m.chatType=chatType; m.modelId=bot.modelId();
    m.externalSenderId=identifier(event.path("user_id")); m.externalGroupId=identifier(event.path("group_id"));
    m.senderName=nickname(event.path("sender").path("nickname"));
    m.content=event.path("raw_message").asText(event.path("message").asText(""));
    if(QqBindingService.isCommand(m.content))return new WebhookResult("ignored",externalId,"绑定指令仅限官方机器人私聊");
    m.eventAt=eventTime(event.path("time"));
    if(!history.receive(m)) return new WebhookResult("duplicate",externalId,"重复消息已忽略");
    String reason=ignored(bot,m,mentioned(event));
    if(reason!=null) return ignore(m,reason);
    return reply(user,m,null);
  }

  /** Persist the receipt before acknowledging; model calls run outside the HTTP request. */
  public JsonNode handleOfficialCallback(String callbackKey, String timestamp, String signature, String rawBody) {
    String botId = repo.botIdByCallbackKey(callbackKey);
    Trace.bind("botId",botId);
    long user = repo.owner(botId);
    Config config = repo.connection(user, botId);
    if (!verifyOfficialSignature(config.signaturePublicKey(), timestamp, signature, rawBody)) {
      repo.callbackStatus(botId, "REJECTED", "INVALID_SIGNATURE", "QQ 官方回调签名校验失败");
      throw new ApiException(401, "BOT_CALLBACK_UNAUTHORIZED", "QQ 官方回调签名校验失败");
    }
    Trace.bind("userId",user);
    Events.info("bot","callback_authenticated");
    JsonNode envelope = official.json(rawBody);
    int op = envelope.path("op" ).asInt(-1);
    if (op == 13) {
      String plainToken = envelope.path("d").path("plain_token").asText("");
      String eventTs = envelope.path("d").path("event_ts").asText(timestamp == null ? "" : timestamp);
      repo.callbackStatus(botId, "VERIFIED", null, null);
      repo.log(botId, "INFO", "CALLBACK_VERIFIED", "QQ 官方回调地址验证成功");
      return json.createObjectNode().put("plain_token", plainToken).put("signature", official.challengeSignature(botId, user, eventTs, plainToken));
    }
    if (op != 0) return json.createObjectNode().put("status", "ignored");
    String eventType = envelope.path("t").asText("");
    repo.callbackStatus(botId,"RECEIVING",null,null);
    return json.createObjectNode().put("status",acceptOfficial(botId,user,eventType,envelope.path("d")));
  }

  String acceptOfficial(String botId,long user,String type,JsonNode data) {
    if (!isOfficialMessageEvent(type)) return "ignored";
    String id=data==null?"":identifier(data.path("id"));
    if(id.isEmpty()) { repo.log(botId,"WARN","MESSAGE_IGNORED","QQ 消息缺少有效消息 ID"); return "ignored"; }
    BotView bot=get(user,botId);
    if(!"qq-official".equals(bot.protocol()))return "ignored";
    boolean group=isOfficialGroupEvent(type);
    Message m=new Message(); m.botId=botId; m.modelId=bot.modelId(); m.chatType=group?"group":"private";
    m.externalMessageId=id; m.externalGroupId=identifier(data.path("group_openid"));
    var author=data.path("author");
    String senderKey=group?"member_openid":"user_openid";
    m.externalSenderId=identifier(author.path(senderKey));
    m.senderName=nickname(author.path("username"));
    m.content=data.path("content").isTextual()?data.path("content").textValue().strip():"";
    // Binding commands must never enter message history or a model request.
    if(QqBindingService.isCommand(m.content)) {
      return !group && bindings.consume(user,bot,m.externalSenderId,m.content) ? "bound" : "ignored";
    }
    m.eventAt=eventTime(data.path("timestamp"));
    if(!history.receive(m)) return "duplicate";
    String reason=ignored(bot,m,"GROUP_AT_MESSAGE_CREATE".equals(type));
    if(m.content.isEmpty() && data.path("attachments").size()>0) reason="UNSUPPORTED_ATTACHMENT";
    if(reason!=null) return ignore(m,reason).status();
    try {
      callbackExecutor.execute(Trace.wrap(() -> {
        try { reply(user,m,type,bot.startedAt()); }
        catch (RuntimeException ex) { Events.error("bot","message_write_failed",ex);repo.log(botId,"ERROR","MESSAGE_WRITE_FAILED","消息处理状态保存失败"); }
      }));
      return "accepted";
    } catch (RejectedExecutionException e) {
      Events.warn("worker","callback_queue_full",e,"botId",botId);
      history.finish(m,MessageState.FAILED,"QUEUE_FULL",null,null);
      repo.log(botId,"WARN","CALLBACK_BACKPRESSURE","QQ 回调处理队列已满");
      return "busy";
    }
  }

  private static String identifier(JsonNode n) {
    if(!n.isTextual() && !n.isIntegralNumber()) return "";
    String value=n.asText().strip();
    return value.length()>255?"":value;
  }
  private static String nickname(JsonNode n) {
    if(!n.isTextual()) return null;
    String name=n.asText().strip();
    return name.isEmpty() || name.length()>128 || name.codePoints().anyMatch(Character::isISOControl)?null:name;
  }
  private static Instant eventTime(JsonNode n) {
    try {
      String value=n.asText("");
      Instant time=value.matches("\\d{10}")?Instant.ofEpochSecond(Long.parseLong(value)):
          value.matches("\\d{13}")?Instant.ofEpochMilli(Long.parseLong(value)):OffsetDateTime.parse(value).toInstant();
      return time.getEpochSecond()>0 && time.getEpochSecond()<=Integer.MAX_VALUE ? time : null;
    } catch(java.time.DateTimeException e) { return null; }
  }
  private static String ignored(BotView bot, Message m, boolean mentioned) {
    boolean group="group".equals(m.chatType);
    if(!"running".equals(bot.status())) return "BOT_STOPPED";
    if(group?!bot.groupChatEnabled():!bot.privateChatEnabled()) return "CHAT_DISABLED";
    if(group && bot.mentionRequired() && !mentioned) return "NOT_MENTIONED";
    if(m.externalSenderId.isBlank() || group && m.externalGroupId.isBlank()) return "MISSING_TARGET";
    if(m.content.isBlank()) return "NO_TEXT";
    return null;
  }
  private WebhookResult ignore(Message m,String reason) {
    history.finish(m,MessageState.IGNORED,reason,null,null);
    repo.log(m.botId,"INFO","MESSAGE_IGNORED","消息已忽略："+reason);
    return new WebhookResult("ignored",m.externalMessageId,reason);
  }

  private WebhookResult reply(long user,Message m,String eventType) {
    return reply(user,m,eventType,null);
  }
  private WebhookResult reply(long user,Message m,String eventType,Instant startedAt) {
    Trace.bind("botId",m.botId);Trace.bind("userId",user);
    if(!history.processing(m)) return new WebhookResult("ignored",m.externalMessageId,"记录已删除或已结束");
    long start=System.nanoTime();
    String reply=null;
    try {
      var model=models.available(user,m.modelId);
      m.modelId=model.id();
      var provider=models.chatProvider(user,model);
      String prompt=repo.systemPrompt(m.botId);
      var turns=new java.util.ArrayList<AiModelClient.Turn>();
      if(prompt!=null && !prompt.isBlank()) turns.add(new AiModelClient.Turn("system",prompt));
      turns.add(new AiModelClient.Turn("user",m.content));
      var input=new AiModelClient.ChatInput(model.modelId(),turns,model.temperature(),model.topP(),
          model.maxOutputTokens()==null?1024:Math.min(model.maxOutputTokens(),2048));
      var answer=models.client(provider).chat(provider,input,new CallControl());
      if(answer==null || answer.content()==null || answer.content().isBlank()) throw new ApiException(502,"EMPTY_MODEL_REPLY","模型返回空内容");
      reply=answer.content();
      if(eventType==null) sendOneBot(m.botId,user,m.chatType,m.externalSenderId,m.externalGroupId,reply);
      else synchronized(runtime.lock(m.botId)) {
        var current=get(user,m.botId);
        if(!java.util.Objects.equals(startedAt,current.startedAt()) || ignored(current,m,"GROUP_AT_MESSAGE_CREATE".equals(eventType))!=null)
          throw new ApiException(409,"BOT_SESSION_CHANGED","机器人会话或接收设置已变更，已取消回复");
        official.send(m.botId,user,m.chatType,"group".equals(m.chatType)?m.externalGroupId:m.externalSenderId,eventType,m.externalMessageId,reply);
      }
    } catch(Exception e) {
      Events.error("bot","reply_failed",e,"phase",reply==null?"model":"send","ms",Events.ms(start));
      String code=e instanceof ApiException api && api.code()!=null && api.code().matches("[A-Z0-9_]{1,80}")?api.code():"BOT_REPLY_FAILED";
      history.finish(m,MessageState.FAILED,code,(System.nanoTime()-start)/1_000_000,reply);
      repo.log(m.botId,"ERROR","MESSAGE_FAILED","机器人回复失败："+code);
      if(eventType==null) throw new ApiException(502,code,"机器人回复失败，请检查运行日志",e);
      return new WebhookResult("failed",m.externalMessageId,code);
    }
    history.finish(m,MessageState.SUCCESS,null,(System.nanoTime()-start)/1_000_000,reply);
    repo.log(m.botId,"INFO","MESSAGE_SENT","机器人消息已处理并发送");
    return new WebhookResult("sent",m.externalMessageId,reply);
  }

  private static boolean isOfficialMessageEvent(String type) {
    return "C2C_MESSAGE_CREATE".equals(type) || isOfficialGroupEvent(type);
  }

  private static boolean isOfficialGroupEvent(String type) {
    return "GROUP_AT_MESSAGE_CREATE".equals(type) || "GROUP_MESSAGE_CREATE".equals(type);
  }

  private boolean verifyOfficialSignature(String publicKey, String timestamp, String signature, String body) {
    if (publicKey == null || publicKey.isBlank() || timestamp == null || signature == null) return false;
    try {
      byte[] key = Base64.getDecoder().decode(publicKey);
      byte[] sig = Base64.getDecoder().decode(signature);
      PublicKey verifier = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key));
      Signature check = Signature.getInstance("Ed25519"); check.initVerify(verifier); check.update((timestamp + body).getBytes(StandardCharsets.UTF_8)); return check.verify(sig);
    } catch (Exception ignored) { return false; }
  }

  public boolean canSend(BotView b){
    return ("onebot11".equals(b.protocol())||"qq-official".equals(b.protocol()))&&"running".equals(b.status())&&(b.privateChatEnabled()||b.groupChatEnabled());
  }
  public record Destination(String chatType,String target,String lastSeen) {
    public boolean bound(){return target.startsWith("B");}
    public String label(){return bound()?"我的已绑定 QQ（私聊 "+target+"）":("group".equals(chatType)?"群聊 ":"私聊 ")+target+"（最近互动："+lastSeen+"）";}
  }
  private List<BotRepository.Contact> contacts(long user,BotView b){
    if(!"qq-official".equals(b.protocol())||!canSend(b))return List.of();
    var rows=new java.util.ArrayList<BotRepository.Contact>();
    if(b.privateChatEnabled())rows.addAll(repo.contacts(user,b.id(),"private"));
    if(b.groupChatEnabled())rows.addAll(repo.contacts(user,b.id(),"group"));
    return rows;
  }
  // Only opaque conversation codes, never QQ OpenIDs or message text, enter the agent context.
  private String code(String bot,BotRepository.Contact c){
    return "Q"+UUID.nameUUIDFromBytes((bot+":"+c.type()+":"+c.openId()).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "").substring(0,12);
  }
  private String boundCode(String bot,QqBindingService.Recipient recipient){
    return "B"+UUID.nameUUIDFromBytes((bot+":binding:"+recipient.id()).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "").substring(0,12);
  }
  public List<BotView> boundBots(long user){
    return list(user).stream().filter(b->"qq-official".equals(b.protocol())&&b.privateChatEnabled()
        &&canSend(b)&&bindings.recipient(user,b.id())!=null).toList();
  }
  public String boundBot(long user,String id){
    if(id!=null&&!id.isBlank()){
      boundVersion(user,id);
      return id;
    }
    var choices=boundBots(user);
    if(choices.isEmpty())throw ApiException.invalid("请先绑定本人 QQ 并启动对应的官方机器人、开启私聊");
    if(choices.size()!=1)throw ApiException.invalid("请在通知设置中选择已绑定的机器人");
    return choices.get(0).id();
  }
  public String boundVersion(long user,String id){
    if(id==null||id.isBlank())throw ApiException.invalid("请先选择已绑定的 QQ 机器人");
    var b=get(user,id);
    if(!"qq-official".equals(b.protocol())||!b.privateChatEnabled())throw ApiException.invalid("仅支持开启私聊的 QQ 官方机器人");
    if(!canSend(b))throw ApiException.invalid(b.statusReason());
    var recipient=bindings.recipient(user,id);
    if(recipient==null)throw ApiException.invalid("该机器人未绑定本人 QQ 或绑定已解除");
    return boundCode(id,recipient);
  }
  public void sendBound(long user,String id,String version,String message){
    if(!boundVersion(user,id).equals(version))throw ApiException.invalid("QQ 绑定已变更，已取消发送");
    sendConfirmed(user,get(user,id),"private",version,message);
  }
  public List<Destination> destinations(long user,BotView b){
    if(!"qq-official".equals(b.protocol())||!canSend(b))return List.of();
    var recipient=b.privateChatEnabled()?bindings.recipient(user,b.id()):null;
    var result=new java.util.ArrayList<Destination>();
    if(recipient!=null)result.add(new Destination("private",boundCode(b.id(),recipient),null));
    for(var c:contacts(user,b)){
      if(recipient!=null&&"private".equals(c.type())&&recipient.openId().equals(c.openId()))continue;
      result.add(new Destination(c.type(),code(b.id(),c),com.studyflow.common.BusinessTime.display(c.lastSeen().atZone(com.studyflow.common.BusinessTime.ZONE))));
    }
    return result;
  }
  private String resolveOfficial(long user,BotView b,String type,String target){
    if(target.startsWith("B")){
      var recipient=bindings.recipient(user,b.id());
      if("private".equals(type)&&recipient!=null&&boundCode(b.id(),recipient).equals(target))return recipient.openId();
      throw ApiException.invalid("QQ 绑定已变更，请重新选择收件人并确认");
    }
    var found=contacts(user,b).stream().filter(c->c.type().equals(type)&&code(b.id(),c).equals(target)).toList();
    if(found.size()!=1)throw ApiException.invalid("未找到唯一的 QQ 官方会话，请先在 QQ 私聊机器人或在群内 @ 机器人，再选择会话代号");
    return found.get(0).openId();
  }
  public BotView outbound(long user,String id,String type,String target){
    var b=get(user,id);
    boolean qq="qq-official".equals(b.protocol());
    if(!"running".equals(b.status()))throw ApiException.invalid(b.statusReason());
    if(!canSend(b)||!("group".equals(type)?b.groupChatEnabled():"private".equals(type)&&b.privateChatEnabled()))throw ApiException.invalid("机器人未开启该会话类型");
    if(qq)resolveOfficial(user,b,type,target);
    else if(!target.matches("[1-9][0-9]{4,11}"))throw ApiException.invalid("请提供正确的 QQ 号或群号");
    return b;
  }
  public void sendConfirmed(long user,BotView selected,String type,String target,String message){
    synchronized(runtime.lock(selected.id())){
      sendLocked(user,selected,type,target,message);
    }
  }
  private void sendLocked(long user,BotView selected,String type,String target,String message){
    var current=outbound(user,selected.id(),type,target);
    if(!current.protocol().equals(selected.protocol())||!java.util.Objects.equals(current.startedAt(),selected.startedAt())||!java.util.Objects.equals(current.name(),selected.name()))
      throw ApiException.invalid("机器人已变更，请重新确认");
    if("qq-official".equals(current.protocol()))official.send(current.id(),user,type,resolveOfficial(user,current,type,target),null,null,message);
    else sendOneBot(selected.id(),user,type,target,target,message);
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
      body.put("auto_escape",true);
      body.put("group".equals(chatType) ? "group_id" : "user_id", Long.parseLong("group".equals(chatType) ? groupId : userId));
      payload = json.writeValueAsString(body);
    } catch (Exception e) {
      throw new ApiException(502, "BOT_REPLY_FAILED", "机器人回复内容无法编码",e);
    }
    var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(payload));
    String token = repo.secret(id, "access_token_encrypted");
    if (token != null && !token.isBlank()) request.header("Authorization", "Bearer " + cipher.decrypt(token, user + ":" + id));
    try {
      var response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build().send(request.build(), HttpResponse.BodyHandlers.ofString());
      if (response.statusCode() < 200 || response.statusCode() >= 300) throw new ApiException(502, "BOT_UPSTREAM_ERROR", "OneBot 消息发送失败");
      var result=json.readTree(response.body());
      if(result==null || !"ok".equals(result.path("status").asText()) || result.path("retcode").asInt(-1)!=0)
        throw new ApiException(502,"BOT_UPSTREAM_ERROR","OneBot 未确认发送成功");
    } catch (ApiException e) { throw e; } catch (Exception e) { throw new ApiException(502, "BOT_UPSTREAM_ERROR", "OneBot 消息发送失败",e); }
  }
  private static boolean mentioned(JsonNode event) { String raw = event.path("raw_message").asText(""); return raw.contains("[CQ:at,") || raw.contains("@" + event.path("self_id").asText()); }
}
