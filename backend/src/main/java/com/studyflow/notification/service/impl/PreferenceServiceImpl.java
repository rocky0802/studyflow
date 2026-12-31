package com.studyflow.notification.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.bot.BotService;
import com.studyflow.common.ApiException;
import com.studyflow.mail.MailService;
import com.studyflow.notification.dto.NotificationRequests.Preferences;
import com.studyflow.notification.event.*;
import com.studyflow.notification.mapper.PreferenceMapper;
import com.studyflow.notification.service.PreferenceService;
import com.studyflow.notification.vo.NotificationViews.*;
import com.studyflow.user.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
public class PreferenceServiceImpl implements PreferenceService {
  private final PreferenceMapper mapper;
  private final com.studyflow.notification.mapper.DeliveryMapper deliveries;
  public String testState(long user,String id) {
    var state=deliveries.testState(user,id);if(state==null) throw ApiException.missing();return state;
  }
  private final ObjectMapper json;
  private final UserRepository users;
  private final UserSecurityRecords limits;
  private final MailService mail;
  private final BotService bots;
  private final ApplicationEventPublisher publisher;
  private final Map<String,String> labels=new LinkedHashMap<>();
  public PreferenceServiceImpl(PreferenceMapper mapper,ObjectMapper json,UserRepository users,UserSecurityRecords limits,
                               MailService mail,BotService bots,ApplicationEventPublisher publisher,com.studyflow.notification.mapper.DeliveryMapper deliveries) {
    this.deliveries=deliveries;
    this.mapper=mapper;this.json=json;this.users=users;this.limits=limits;this.mail=mail;this.bots=bots;this.publisher=publisher;
    for(var kind:NoticeKind.values()) if(kind.configurable()) labels.put(kind.name(),kind.title);
  }
  private Settings defaults(boolean enabled) {
    var events=new LinkedHashMap<String,Boolean>();labels.keySet().forEach(k->events.put(k,true));
    return new Settings(enabled,false,false,false,false,"","","",false,"22:00","08:00","Asia/Shanghai",events,labels,"");
  }
  public Settings get(long user) {
    var row=mapper.find(user);
    if(row==null || row.options()==null) return defaults(row==null||row.enabled());
    try {
      var p=json.readValue(row.options(),Settings.class);
      var events=defaults(true).events();events.putAll(p.events());
      return new Settings(row.enabled(),p.browser(),p.sound(),p.email()&&row.email(),p.qqBot()&&row.qq(),p.accountId(),p.recipient(),p.botId(),
          p.quiet(),p.start(),p.end(),p.timezone(),events,labels,p.destinationVersion());
    } catch(java.io.IOException e) { throw new ApiException(500,"NOTIFICATION_SETTINGS","通知设置读取失败",e); }
  }
  private static <T> T or(T value,T fallback) { return value==null?fallback:value; }
  @Transactional
  public Settings save(long user,Preferences input) {
    var owner=users.lock(user);
    var next=defaults(true);
    if(input!=null) {
      var old=get(user);
      var events=old.events();
      if(input.events()!=null) {
        if(!labels.keySet().containsAll(input.events().keySet())) throw ApiException.invalid("不支持的通知事件");
        events.putAll(input.events());
      }
      String start=or(input.start(),old.start()),end=or(input.end(),old.end()),zone=or(input.timezone(),old.timezone());
      try { LocalTime.parse(start);LocalTime.parse(end); }
      catch(DateTimeException e) { throw ApiException.invalid("免打扰时间无效"); }
      if(start.equals(end)||!ZoneId.getAvailableZoneIds().contains(zone)) throw ApiException.invalid("请检查时区和免打扰起止时间");
      String account=or(input.accountId(),old.accountId()),recipient=or(input.recipient(),old.recipient()),bot=or(input.botId(),old.botId());
      boolean verified=owner.emailVerified()&&owner.email().equalsIgnoreCase(recipient);
      boolean email=or(input.email(),old.email()&&verified);
      boolean qq=or(input.qqBot(),old.qqBot());
      if(qq&&(!old.qqBot()||!bot.equals(old.botId()))) bot=bots.boundBot(user,bot);
      else if(!bot.isEmpty()&&!bot.equals(old.botId())) bots.get(user,bot);
      if(!account.isEmpty()&&!account.equals(old.accountId())) mail.account(user,Long.parseLong(account));
      if(email && (account.isBlank()||!verified))
        throw ApiException.invalid("请选择发件账户并确认个人中心已验证的本人邮箱");
      if(email&&!old.email()) mail.account(user,Long.parseLong(account));
      boolean changed=email!=old.email()||!account.equals(old.accountId())||!recipient.equals(old.recipient());
      next=new Settings(or(input.inApp(),old.inApp()),or(input.browser(),old.browser()),or(input.sound(),old.sound()),email,qq,
          account,recipient,bot,or(input.quiet(),old.quiet()),start,end,zone,events,labels,changed?UUID.randomUUID().toString():old.destinationVersion());
    }
    try { mapper.save(user,next.inApp(),next.email(),next.qqBot(),json.writeValueAsString(next)); }
    catch(java.io.IOException e) { throw new IllegalStateException(e); }
    publisher.publishEvent(new Notice.Change(user,"preferences"));return next;
  }
  public Channels channels(long user) {
    var owner=users.require(user);
    var choices=bots.boundBots(user);
    return new Channels(mail.accounts(user).stream().map(a->new Channel(a.id(),a.emailAddress(),a.connectionStatus())).toList(),
        choices.stream().map(b->new Channel(b.id(),b.name(),b.status())).toList(),owner.emailVerified()?owner.email():"",!choices.isEmpty(),
        choices.isEmpty()?"请先绑定本人 QQ 并启动对应的官方机器人、开启私聊。":"仅向本人发送事件标题和时间，受 QQ 主动消息权限和频率限制。");
  }
  public String test(long user,String channel) {
    limits.limit(user,"NOTIFICATION_TEST",3,Duration.ofMinutes(10));
    if(!channel.equals("email")) throw ApiException.invalid("该渠道暂不支持服务端测试");
    var settings=get(user);var owner=users.require(user);
    if(!settings.email()||!owner.emailVerified()||!owner.email().equalsIgnoreCase(settings.recipient())) throw ApiException.invalid("请先配置并启用邮件通知");
    mail.account(user,Long.parseLong(settings.accountId()));
    String id=UUID.randomUUID().toString();
    publisher.publishEvent(new Notice(user,NoticeKind.EMAIL_TEST,null,id,Instant.now(),"",Set.of("email")));
    testState(user,id);return id;
  }
}
