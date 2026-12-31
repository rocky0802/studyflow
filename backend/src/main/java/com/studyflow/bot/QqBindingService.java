package com.studyflow.bot;

import com.studyflow.common.ApiException;
import com.studyflow.user.UserSecurityRecords;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import com.studyflow.logging.Events;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class QqBindingService {
  private static final String PREFIX = "绑定StudyFlow";
  public record Code(String code, String command, Instant expiresAt, Instant serverNow, String botId, String botName) {}
  public record Option(String botId,String botName,boolean available,String reason) {}
  private record Challenge(Code code, String app, java.util.concurrent.atomic.AtomicInteger failures) {}
  record Recipient(long id, String openId) {}
  private final Map<Long,Challenge> pending = new ConcurrentHashMap<>();
  private final JdbcTemplate db;
  private final BotRepository bots;
  private final BotRuntimeManager runtime;
  private final UserSecurityRecords security;

  public QqBindingService(JdbcTemplate db, BotRepository bots, BotRuntimeManager runtime, UserSecurityRecords security) {
    this.db = db;
    this.bots = bots;
    this.runtime = runtime;
    this.security = security;
  }

  public List<Option> options(long user){
    return runtime.list(user).stream().filter(b->"qq-official".equals(b.protocol())).map(b->{
      String reason=!b.privateChatEnabled()?"未开启私聊":!"running".equals(b.status())?
          java.util.Objects.requireNonNullElse(b.statusReason(),"QQ 网关未就绪"):null;
      if(reason==null){
        String app=bots.connection(user,b.id()).appId();
        if(app==null||app.isBlank())reason="未配置 AppID";
      }
      return new Option(b.id(),b.name(),reason==null,reason);
    }).toList();
  }

  public Code issue(long user) { return issue(user,null); }
  public Code issue(long user,String selected) {
    security.limit(user,"QQ_CODE",10,java.time.Duration.ofMinutes(5));
    Instant now = Instant.now();
    pending.values().removeIf(c -> !c.code().expiresAt().isAfter(now));
    if (db.queryForObject("SELECT COUNT(*) FROM studyflow_user_bindings WHERE user_id=? AND platform='qq'", Integer.class, user) > 0)
      throw ApiException.invalid("已绑定 QQ，请先解除旧绑定");
    var options=options(user);
    var choices=options.stream().filter(o->selected==null?o.available():o.botId().equals(selected)).toList();
    if(choices.isEmpty())throw ApiException.invalid(selected!=null?"未找到本账号的指定官方机器人":options.isEmpty()?"本账号没有 QQ 官方机器人":options.get(0).reason());
    if(choices.size()!=1)throw ApiException.invalid("请选择用于绑定的机器人");
    var option=choices.get(0);
    if(!option.available())throw ApiException.invalid(option.reason());
    synchronized(runtime.lock(option.botId())){
      var bot=runtime.live(user,bots.get(user,option.botId()));
      if(!"running".equals(bot.status()))throw ApiException.invalid(bot.statusReason());
      if(!bot.privateChatEnabled())throw ApiException.invalid("未开启私聊");
      String app=bots.connection(user,bot.id()).appId();
      if(app==null||app.isBlank())throw ApiException.invalid("未配置 AppID");
      String token=UUID.randomUUID().toString().replace("-", "");
      Instant issued=Instant.now();
      Code code=new Code(token,PREFIX+" "+token,issued.plusSeconds(300),issued,bot.id(),bot.name());
      pending.put(user,new Challenge(code,app,new java.util.concurrent.atomic.AtomicInteger()));
      Events.info("bot","binding_requested","botId",bot.id(),"userId",user);
      return code;
    }
  }

  static boolean isCommand(String content) { return content.contains(PREFIX); }

  @Transactional
  public boolean consume(long user, BotDtos.BotView bot, String sender, String command) {
    Challenge challenge = pending.get(user);
    if(challenge==null||!challenge.code().botId().equals(bot.id())||sender==null||!sender.matches("[A-Za-z0-9_-]{1,255}"))return false;
    if(!challenge.code().command().equals(command)){
      if(challenge.failures().incrementAndGet()>=10)pending.remove(user,challenge);
      Events.info("bot","binding_rejected","botId",bot.id());
      return false;
    }
    String app=challenge.app();
    var current=runtime.live(user,bots.get(user,bot.id()));
    if (!"qq-official".equals(current.protocol())||!current.privateChatEnabled()||!"running".equals(current.status())
        || !app.equals(bots.connection(user,bot.id()).appId())
        || !challenge.code().expiresAt().isAfter(Instant.now()) || !pending.remove(user,challenge)) return false;
    try {
      db.update("INSERT INTO studyflow_user_bindings(user_id,platform,app_id,external_user_id) VALUES (?,'qq',?,?)",user,app,sender);
    } catch (DuplicateKeyException duplicate) {
      Events.info("bot","binding_conflict","botId",bot.id());
      return false;
    }
    security.audit(user,"QQ_BOUND");
    Events.info("bot","binding_verified","botId",bot.id(),"userId",user);
    return true;
  }

  public void revoke(long user) { pending.remove(user); }

  Recipient recipient(long user, String botId) {
    return db.query("""
        SELECT u.id,u.external_user_id FROM studyflow_user_bindings u
        JOIN studyflow_bots b ON b.user_id=u.user_id
        JOIN studyflow_bot_connections c ON c.bot_id=b.id AND c.app_id=u.app_id
        WHERE u.user_id=? AND u.platform='qq' AND b.id=? AND u.app_id<>''
        """, (r,n) -> new Recipient(r.getLong(1),r.getString(2)),user,botId).stream().findFirst().orElse(null);
  }
}
