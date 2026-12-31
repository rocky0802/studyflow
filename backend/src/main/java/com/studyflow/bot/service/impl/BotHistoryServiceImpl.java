package com.studyflow.bot.service.impl;
import com.studyflow.logging.Trace;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.entity.BotRecord.*;
import com.studyflow.bot.mapper.*;
import com.studyflow.bot.service.BotHistoryService;
import com.studyflow.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;

@Service
public class BotHistoryServiceImpl implements BotHistoryService {
  private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
  private final BotMessageMapper messages;
  private final BotLogMapper logs;
  private final BotReceiptMapper receipts;
  private final boolean mysql;
  private final org.springframework.beans.factory.ObjectProvider<com.studyflow.bot.BotRuntimeManager> runtime;

  public BotHistoryServiceImpl(BotMessageMapper messages, BotLogMapper logs, BotReceiptMapper receipts,
      @Value("${spring.datasource.url}") String url, org.springframework.beans.factory.ObjectProvider<com.studyflow.bot.BotRuntimeManager> runtime) {
    this.runtime=runtime;
    this.messages = messages; this.logs = logs; this.receipts = receipts;
    mysql = url.startsWith("jdbc:mysql:");
  }

  private static boolean present(String s) { return s != null && !s.isBlank(); }
  private static void option(String value, String... allowed) {
    if (value != null && !List.of(allowed).contains(value)) throw ApiException.invalid("筛选条件无效");
  }

  private <T> QueryWrapper<T> query(long user, History kind, Filter f) {
    List<String> ids = messages.owned(user);
    var w = new QueryWrapper<T>();
    if (f.botId() != null) {
      if (!ids.contains(f.botId())) throw ApiException.missing();
      w.eq("bot_id", f.botId());
    } else if (ids.isEmpty()) w.apply("1=0");
    else w.in("bot_id", ids);
    String text = present(f.keyword()) ? f.keyword().strip() : null;
    if (kind == History.logs) {
      if (f.direction()!=null || f.source()!=null || f.status()!=null) throw ApiException.invalid("日志筛选条件无效");
      option(f.level(), "DEBUG", "INFO", "WARN", "ERROR");
      if (f.category()!=null && !present(f.category())) throw ApiException.invalid("事件类型不能为空");
      w.eq(f.level()!=null,"level",f.level()).eq(f.category()!=null,"event_type",f.category());
      if (text!=null) w.apply("(LOCATE(LOWER({0}),LOWER(message))>0 OR LOCATE(LOWER({0}),LOWER(event_type))>0)",text);
    } else {
      if (f.level()!=null || f.category()!=null) throw ApiException.invalid("消息筛选条件无效");
      option(f.direction(),"incoming","outgoing"); option(f.source(),"private","group");
      option(f.status(),"success","failed","ignored","processing","received");
      w.eq(f.direction()!=null,"direction",f.direction()).eq(f.source()!=null,"chat_type",f.source());
      if ("success".equals(f.status())) w.in("message_status","SUCCESS","SENT");
      else if (f.status()!=null) w.eq("message_status",f.status().toUpperCase(Locale.ROOT));
      if (text!=null) w.apply("(LOCATE(LOWER({0}),LOWER(content))>0 OR LOCATE(LOWER({0}),LOWER(sender_name))>0)",text);
    }
    return w;
  }

  // MySQL TIMESTAMP is an instant. Convert at the SQL boundary, without assuming the session matches Connector/J.
  private Instant now() { return Instant.ofEpochMilli(mysql ? messages.mysqlTimeMillis() : System.currentTimeMillis()); }
  private static BigDecimal seconds(Instant value) { return BigDecimal.valueOf(value.toEpochMilli(),3); }
  private <T> QueryWrapper<T> before(QueryWrapper<T> w, Instant end) {
    return mysql ? w.apply("created_at < FROM_UNIXTIME({0})", seconds(end)) : w.lt("created_at",end);
  }
  private QueryWrapper<Message> display(QueryWrapper<Message> w) {
    return mysql ? w.select("id,bot_id,direction,chat_type,content,message_status,model_id,latency_ms,sender_name,external_sender_id,error_code",
        "UNIX_TIMESTAMP(created_at) AS created_seconds", "UNIX_TIMESTAMP(event_at) AS event_seconds") : w;
  }
  private static int validPage(long count,int page,int size) {
    return (int)Math.min(page,Math.max(1,(count+size-1)/size));
  }
  private static <T> QueryWrapper<T> limit(QueryWrapper<T> w,int page,int size) {
    return w.orderByDesc("created_at","id").last("LIMIT "+size+" OFFSET "+((long)(page-1)*size));
  }

  @Override @Transactional(readOnly=true)
  public HistoryPage<?> page(long user, History kind, Filter filter, int page, int size) {
    if (page<1 || size<1 || size>500) throw ApiException.invalid("分页参数无效");
    Instant cutoff=now();
    if (kind==History.logs) {
      QueryWrapper<Log> w=before(query(user,kind,filter),cutoff);
      long total=logs.selectCount(w);
      page=validPage(total,page,size);
      if(mysql) w.select("id,bot_id,level,event_type,message","UNIX_TIMESTAMP(created_at) AS created_seconds");
      var items=logs.selectList(limit(w,page,size)).stream().map(l -> new LogView(l.id,l.botId,l.level,l.eventType,l.message,l.created())).toList();
      var categories=logs.selectObjs(this.<Log>query(user,kind,Filter.bot(null)).select("DISTINCT event_type").orderByAsc("event_type"))
          .stream().map(Object::toString).toList();
      return new HistoryPage<>(items,total,page,size,cutoff,categories);
    }
    QueryWrapper<Message> w=before(query(user,kind,filter),cutoff);
    long total=messages.selectCount(w);
    page=validPage(total,page,size);
    var items=messages.selectList(limit(display(w),page,size)).stream().map(m -> view(m,null)).toList();
    return new HistoryPage<>(items,total,page,size,cutoff,List.of());
  }

  private static MessageView view(Message m,String reply) {
    String sender="机器人";
    if ("incoming".equals(m.direction)) {
      sender=present(m.senderName) ? m.senderName : "QQ 用户";
      if (!present(m.senderName) && m.externalSenderId!=null && m.externalSenderId.length()>4)
        sender+=" · ****"+m.externalSenderId.substring(m.externalSenderId.length()-4);
    }
    String state="SENT".equals(m.messageStatus)?"success":m.messageStatus.toLowerCase(Locale.ROOT);
    return new MessageView(m.id,m.botId,m.direction,m.chatType,m.content,state,m.modelId,m.latencyMs,m.created(),sender,m.errorCode,m.eventTime(),reply);
  }

  @Override public MessageView detail(long user,String id) {
    var m=messages.selectOne(display(query(user,History.messages,Filter.bot(null))).eq("id",id));
    if(m==null) throw ApiException.missing();
    var reply=messages.selectOne(Wrappers.<Message>lambdaQuery().eq(Message::getBotId,m.botId)
        .eq(Message::getReplyToId,m.id).eq(Message::getDirection,"outgoing"));
    return view(m,reply==null?null:reply.content);
  }

  @Override @Transactional
  public Deleted delete(long user, History kind, List<String> ids) {
    if(ids==null || ids.isEmpty() || ids.size()>100 || new HashSet<>(ids).size()!=ids.size()) throw ApiException.invalid("请选择 1 至 100 条不同的记录");
    int count=kind==History.logs ? logs.delete(this.<Log>query(user,kind,Filter.bot(null)).in("id",ids))
        : messages.delete(this.<Message>query(user,kind,Filter.bot(null)).in("id",ids));
    if(count!=ids.size()) throw ApiException.missing(); // Roll back mixed-owner or stale selections.
    return new Deleted(count);
  }

  @Override @Transactional
  public Deleted clear(long user, History kind, Clear command) {
    Filter f=command.filter()==null?Filter.bot(null):command.filter();
    boolean narrowed=present(f.keyword()) || present(f.source()) || present(f.direction()) || present(f.status()) || present(f.level()) || present(f.category());
    boolean valid=switch(command.scope()) {
      case ALL -> f.equals(Filter.bot(null));
      case BOT -> present(f.botId()) && f.equals(Filter.bot(f.botId()));
      case FILTERED -> narrowed;
    };
    if(!valid || command.before().isAfter(now())) throw ApiException.invalid("请明确清理范围和有效截止时间");
    return new Deleted(kind==History.logs ? logs.delete(before(this.<Log>query(user,kind,f),command.before()))
        : messages.delete(before(this.<Message>query(user,kind,f),command.before())));
  }

  @Override @Transactional(readOnly=true)
  public Statistics statistics(long user) {
    var ids=messages.owned(user);
    if(ids.isEmpty()) return new Statistics(0,0,0,null,0,0,0);
    var day=now().atZone(BEIJING).toLocalDate();
    var start=day.atStartOfDay(BEIJING).toInstant();
    var end=day.plusDays(1).atStartOfDay(BEIJING).toInstant();
    var w=new QueryWrapper<Message>().in("bot_id",ids);
    long count=messages.selectCount(w);
    if(mysql) w.apply("created_at >= FROM_UNIXTIME({0})",seconds(start)); else w.ge("created_at",start);
    before(w,end);
    long received=messages.selectCount(w.clone().eq("direction","incoming").ne("message_status","IGNORED"));
    w.eq("direction","outgoing").in("message_status","SENT","SUCCESS");
    long sent=messages.selectCount(w);
    var averages=messages.selectObjs(w.select("AVG(latency_ms)").isNotNull("model_id").ge("latency_ms",0));
    Long average=averages.isEmpty() || averages.get(0)==null ? null : Math.round(((Number)averages.get(0)).doubleValue());
    var manager=runtime.getIfAvailable();
    long online=manager==null?0:manager.list(user).stream().filter(b->"running".equals(b.status())).count();
    return new Statistics(ids.size(),online,received+sent,average,received,sent,count);
  }
  @Override public BotStatistics statistics(long user,String botId) {
    if(!messages.owned(user).contains(botId)) throw ApiException.missing();
    return messages.statistics(botId);
  }

  @Override @Transactional
  public boolean receive(Message m) {
    Receipt key=new Receipt(); key.botId=m.botId; key.eventType="MESSAGE_RECEIPT";
    try {
      key.externalEventId="msg:"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(m.externalMessageId.getBytes(StandardCharsets.UTF_8)));
      receipts.insert(key);
    } catch (DuplicateKeyException duplicate) { return false; }
    catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    m.direction="incoming"; m.messageStatus=MessageState.RECEIVED.name();
    Instant eventAt=m.eventAt;
    if(mysql) m.eventAt=null;
    messages.insert(m);
    if(mysql && eventAt!=null) messages.update(Wrappers.<Message>lambdaUpdate().eq(Message::getId,m.id)
        .setSql("event_at=FROM_UNIXTIME({0})",seconds(eventAt)));
    return true;
  }

  @Override @Transactional
  public boolean processing(Message m) {
    return messages.update(Wrappers.<Message>lambdaUpdate().eq(Message::getId,m.id).eq(Message::getBotId,m.botId)
        .eq(Message::getMessageStatus,"RECEIVED").set(Message::getMessageStatus,"PROCESSING"))==1;
  }

  @Override @Transactional
  public void finish(Message m,MessageState state,String error,Long latency,String reply) {
    int changed=messages.update(Wrappers.<Message>lambdaUpdate().eq(Message::getId,m.id).eq(Message::getBotId,m.botId)
        .in(Message::getMessageStatus,"RECEIVED","PROCESSING").set(Message::getMessageStatus,state.name())
        .set(Message::getModelId,m.modelId)
        .set(Message::getErrorCode,error).set(Message::getLatencyMs,latency).setSql("completed_at=CURRENT_TIMESTAMP(3)"));
    // Only a generated reply represents a send attempt. Model/queue failures end the incoming row alone.
    if(changed==0 || reply==null) return;
    var out=new Message(); out.botId=m.botId; out.direction="outgoing"; out.chatType=m.chatType;
    out.replyToId=m.id; out.modelId=m.modelId; out.errorCode=error; out.latencyMs=latency;
    out.content=reply; out.messageStatus=state==MessageState.SUCCESS?"SENT":"FAILED";
    if (!mysql) out.completedAt=Instant.now();
    messages.insert(out);
    if (mysql) messages.update(Wrappers.<Message>lambdaUpdate().eq(Message::getId,out.id).setSql("completed_at=created_at"));
  }

  @Override @Transactional @Scheduled(initialDelay=60000,fixedDelay=60000)
  public void recover() {
    Trace.independent(this::recoverStaleMessages).run();
  }
  private void recoverStaleMessages() {
    var w=Wrappers.<Message>lambdaUpdate().eq(Message::getDirection,"incoming").in(Message::getMessageStatus,"RECEIVED","PROCESSING")
        .set(Message::getMessageStatus,"FAILED").set(Message::getErrorCode,"PROCESSING_TIMEOUT").setSql("completed_at=CURRENT_TIMESTAMP(3)");
    Instant stale=now().minusSeconds(600);
    if(mysql) w.apply("created_at < FROM_UNIXTIME({0})",seconds(stale)); else w.apply("created_at < {0}",stale);
    messages.update(w);
    logs.delete(before(new QueryWrapper<Log>(),now().minusSeconds(5*86400L)));
  }
}
