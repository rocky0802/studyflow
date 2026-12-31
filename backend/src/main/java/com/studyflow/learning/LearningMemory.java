package com.studyflow.learning;

import static com.studyflow.learning.MemoryRules.*;
import static com.studyflow.learning.LearningPreferences.conflict;
import com.studyflow.common.ApiException;
import com.studyflow.logging.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LearningMemory {
  public record Memory(String summary,long version,long generation,String status,Instant updatedAt,boolean enabled,long revision) {}
  record Fact(long id,String category,String content,String source,String key) {}
  private record Message(String text,String conversation,String message) {}
  private record Batch(long user,long generation,LearningContextService.ModelSnapshot snapshot) {}
  private final Map<Batch,List<Message>> pending=new HashMap<>();
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final LearningPreferences prefs;
  private final LearningModel model;
  private final Executor executor;

  public LearningMemory(JdbcTemplate db,TransactionTemplate tx,LearningPreferences prefs,LearningModel model,@Qualifier("aiExecutor") Executor executor) {
    this.db=db;this.tx=tx;this.prefs=prefs;this.model=model;this.executor=executor;
  }
  public Memory read(long user) {
    return db.query("""
        SELECT s.summary,s.version,s.generation,s.status,s.updated_at,p.learning_memory_enabled,p.learning_revision
        FROM studyflow_user_preferences p LEFT JOIN user_memory_summary s ON s.user_id=p.user_id WHERE p.user_id=?
        """,(r,n)->{
          Instant updated=r.getTimestamp(5)==null?null:r.getTimestamp(5).toInstant();
          String status=Objects.toString(r.getString(4),"EMPTY");
          if(status.equals("GENERATING") && (updated==null || updated.isBefore(Instant.now().minusSeconds(120))))status="FAILED";
          return new Memory(Objects.toString(r.getString(1),""),r.getLong(2),r.getLong(3),status,updated,r.getBoolean(6),r.getLong(7));
        },user)
        .stream().findFirst().orElse(new Memory("",0,0,"EMPTY",null,false,0));
  }
  private Memory lock(long user) {
    prefs.lock(user);
    db.update("INSERT INTO user_memory_summary(user_id,summary,version,status) VALUES (?,'',0,'EMPTY') ON DUPLICATE KEY UPDATE user_id=user_id",user);
    return read(user);
  }
  private Memory check(long user,long version) {
    var state=lock(user);
    if(state.version()!=version) throw conflict();
    if(!state.enabled()) throw ApiException.invalid("请先开启个性化学习记忆");
    return state;
  }
  @Transactional public Memory toggle(long user,boolean enabled,long version) {
    var state=lock(user);
    if(state.version()!=version) throw conflict();
    if(enabled!=state.enabled()) prefs.consent(user,enabled);
    return read(user);
  }
  @Transactional public Memory clear(long user,long version) {
    var state=lock(user);
    if(state.version()!=version) {
      if(state.summary().isEmpty() && state.version()==version+1) return state;
      throw conflict();
    }
    int count=db.update("DELETE FROM user_memory WHERE user_id=?",user);
    synchronized(pending) {pending.keySet().removeIf(b->b.user()==user);}
    Events.info("memory","cleared","count",count);
    return publish(user,true);
  }
  public static String explicitFact(String raw) {
    String command=normalizeCommand(raw);
    if(!REMEMBER.matcher(command).find() || !candidate(command) || GOAL.matcher(command).matches())return null;
    return statement(command);
  }
  public static String preview(String fact) {
    if(!safe(fact))throw ApiException.invalid("请仅提供不含敏感信息的学习事实");
    String summary=distill(fact);
    if(!safe(summary))throw ApiException.invalid("无法提炼这条记忆，请精简后重试");
    return summary;
  }
  @Transactional public Memory append(long user,long version,String fact,String conversation,String message) {
    check(user,version);
    if(!safe(fact) || !store(user,category(fact),new Message(fact,conversation,message),"EXPLICIT",1,false))
      throw ApiException.invalid("未保存，请检查内容或在学习偏好中编辑已有记忆");
    return publish(user,true);
  }
  @Transactional public Memory edit(long user,String text,long version) {
    check(user,version);
    var lines=new LinkedHashMap<String,String>();
    var labels=new HashMap<String,String>();
    for(String raw:text.lines().toList()) {
      String line=raw.strip();if(line.isEmpty())continue;
      int i=line.indexOf('：');String label=i>0?line.substring(0,i):"";
      if(CATEGORIES.contains(label)) line=line.substring(i+1).strip();else label=category(line);
      if(!safe(line)) throw ApiException.invalid("每条记忆限 500 字，请移除敏感信息或指令");
      String key=key(line);
      if(lines.containsKey(key) && !lines.get(key).equals(line)) throw ApiException.invalid("请合并同一偏好的不同表述");
      lines.put(key,line);labels.put(key,label);
    }
    if(lines.isEmpty()) throw ApiException.invalid("如需删除全部内容，请使用清空记忆");
    var old=facts(user);
    for(var f:old) if(!lines.containsKey(f.key())) forget(user,f.id());
    lines.forEach((k,line)->store(user,labels.get(k),new Message(line,null,null),"MANUAL",1,true));
    return publish(user,true);
  }

  List<Fact> facts(long user) {
    return db.query("SELECT id,category,content,source_type,normalized_key FROM user_memory WHERE user_id=? AND status='ACTIVE' ORDER BY importance DESC,updated_at DESC,id",
        (r,n)->new Fact(r.getLong(1),r.getString(2),r.getString(3),r.getString(4),r.getString(5)),user);
  }
  private void forget(long user,long id) {
    int count=db.update("UPDATE user_memory SET status='FORGOTTEN',content='',source_conversation_id=NULL,source_message_id=NULL,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND id=? AND status='ACTIVE'",user,id);
    Events.info("memory","forgotten","count",count);
  }
  private boolean store(long user,String label,Message m,String source,double confidence,boolean replace) {
    String content=source.equals("MANUAL")?m.text():preview(m.text());
    String key=key(m.text());
    var existing=db.queryForList("SELECT CASE WHEN status='ACTIVE' THEN source_type ELSE 'FORGOTTEN' END FROM user_memory WHERE user_id=? AND normalized_key=?",String.class,user,key);
    int priority=switch(source) {case "MANUAL" -> 5;case "AUTO" -> 2;default -> 4;};
    if(existing.isEmpty()) {
      db.update("""
          INSERT INTO user_memory(user_id,normalized_key,category,content,source_type,source_conversation_id,source_message_id,importance,confidence)
          VALUES(?,?,?,?,?,?,?,?,?)
          """,user,key,label,content,source,m.conversation(),m.message(),priority,confidence);
    } else {
      if(source.equals("AUTO") || (!replace && (existing.contains("MANUAL") || existing.contains("FORGOTTEN")
          || source.equals("PREFERENCE") && existing.contains("EXPLICIT")))) return false;
      db.update("""
          UPDATE user_memory SET category=?,content=?,source_type=?,source_conversation_id=?,source_message_id=?,importance=?,confidence=?,
            status='ACTIVE',updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND normalized_key=?
          """,label,content,source,m.conversation(),m.message(),priority,confidence,user,key);
    }
    Events.info("memory",existing.isEmpty()?"added":"updated","count",1);
    return true;
  }
  // Version protects interactive edits; generation also invalidates queued work after a user decision.
  private Memory publish(long user,boolean barrier) {
    var all=facts(user);
    String summary=String.join("\n",all.stream().sorted(Comparator.comparingInt(f->CATEGORIES.indexOf(f.category())))
        .map(f->f.category()+"："+f.content()).toList());
    if(all.size()>40 || summary.length()>8000) throw ApiException.invalid("摘要最多 40 条、含分类共 8000 字，请精简");
    db.update("""
        UPDATE user_memory_summary SET summary=?,version=version+1,generation=generation+?,status=?,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=?
        """,summary,barrier?1:0,summary.isEmpty()?"EMPTY":"READY",user);
    prefs.invalidateSuggestions(user);
    return read(user);
  }
  public Memory refresh(long user,long version) {
    long start=System.nanoTime();
    var all=tx.execute(s->{
      var state=check(user,version);
      if(state.summary().isBlank()) throw ApiException.invalid("还没有可整理的记忆");
      if(state.status().equals("GENERATING")) throw conflict();
      db.update("UPDATE user_memory_summary SET status='GENERATING',version=version+1,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=?",user);
      return facts(user);
    });
    try {
      var result=model.classify(user,REFRESH,all);
      Set<Long> ids=new HashSet<>();all.forEach(f->ids.add(f.id()));
      if(!result.isArray() || result.size()!=ids.size()) throw ApiException.invalid("摘要分类不完整");
      for(var entry:result) if(!entry.path("id").isIntegralNumber() || !ids.remove(entry.path("id").asLong()) || !CATEGORIES.contains(entry.path("category").asText())) throw ApiException.invalid("摘要分类无效");
      return tx.execute(s->{
        check(user,version+1);
        for(var entry:result) {
          var fact=all.stream().filter(f->f.id()==entry.get("id").asLong()).findFirst().orElseThrow();
          if(fact.source().equals("MANUAL"))continue;
          db.update("UPDATE user_memory SET category=?,content=? WHERE user_id=? AND id=? AND status='ACTIVE'",
              entry.get("category").asText(),preview(fact.content()),user,fact.id());
        }
        return publish(user,false);
      });
    } catch(RuntimeException e) {
      String status=e instanceof ApiException a && a.status()==503?"UNAVAILABLE":"FAILED";
      db.update("UPDATE user_memory_summary SET status=? WHERE user_id=? AND version=? AND status='GENERATING'",status,user,version+1);
      Events.warn("memory","refresh_failed",e);throw e;
    } finally {Events.info("memory","refresh_finished","ms",Events.ms(start));}
  }

  public String submitted(long user,long generation,String conversation,String message,String raw,LearningContextService.ModelSnapshot snapshot) {
    String text=normalizeCommand(raw);
    try {
      var goal=GOAL.matcher(text);
      if(goal.matches()) {
        int minutes=Integer.parseInt(goal.group(1));prefs.goal(user,minutes);
        return "每日学习目标已设置为 "+minutes+" 分钟";
      }
      var remember=REMEMBER.matcher(text);var forget=FORGET.matcher(text);
      boolean remove=forget.find(),command=remember.find();
      boolean explicit=command || text.matches("^(以后|今后|每次|我更喜欢|我希望以后|我偏好).*" );
      if(generation<0) return explicit||remove?"个性化记忆未开启，未更改记忆":null;
      if(!remove && (!explicit || !definite(text))) {
        if(command) {
          if(!candidate(text) || !statement(text).matches("^(我|本人).*"))
            return "未保存，请说明需要长期记住的学习目标或偏好";
          boolean queued=enqueue(new Batch(user,generation,snapshot),new Message(text,conversation,message));
          return queued?"已提交后台判断，尚未确认保存，请在学习偏好中查看结果":"记忆任务繁忙，未保存";
        }
        if(candidate(text)) enqueue(new Batch(user,generation,snapshot),new Message(text,conversation,message));
        return null;
      }
      String fact=remove?forget.replaceFirst("").strip().replaceFirst("[。！!]+$",""):statement(text);
      if(!safe(fact) || !remove && !candidate(text))return "未保存，请仅提供明确的长期学习偏好，不要包含凭据或资料正文";
      return tx.execute(s->{
        var state=lock(user);
        if(!state.enabled() || state.generation()!=generation) throw conflict();
        if(remove) {
          String term=fact.replaceFirst("(的)?(记忆|偏好)$","");
          var matches=facts(user).stream().filter(f->f.content().toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT)) || f.category().equals(term) || f.content().equals(distill(term))).toList();
          if(term.length()<2 || matches.size()!=1) return "没有唯一匹配的记忆，请在学习偏好中编辑摘要";
          forget(user,matches.get(0).id());
        } else {
          boolean replace=text.matches(".*(更新偏好为|更新我的学习目标为|改为|改用|改成|替换为).*");
          if(!store(user,category(fact),new Message(fact,conversation,message),command?"EXPLICIT":"PREFERENCE",1,replace))
            return "未覆盖已有或已遗忘的偏好，请明确要求更新偏好或编辑摘要";
        }
        publish(user,true);
        return remove?"已移除匹配的长期记忆":"个性化学习记忆已更新";
      });
    } catch(RuntimeException e) {
      Events.warn("memory","submission_failed",e);
      return e instanceof ApiException a?a.getMessage():"未能保存学习偏好或记忆，请稍后重试";
    }
  }

  private boolean enqueue(Batch batch,Message message) {
    synchronized(pending) {
      var queue=pending.get(batch);
      if(queue!=null) return queue.size()<5 && queue.add(message);
      if(pending.size()>=256)return false;
      pending.put(batch,new ArrayList<>(List.of(message)));
    }
    Runnable run=Trace.wrap(()->{
      List<Message> messages;
      synchronized(pending) {messages=pending.remove(batch);}
      if(messages==null)return;
      try {extract(batch,messages);} catch(RuntimeException e) {Events.warn("memory","extraction_failed",e);}
    });
    CompletableFuture.delayedExecutor(1000,TimeUnit.MILLISECONDS).execute(()->{
      try {executor.execute(run);} catch(RuntimeException e) {
        synchronized(pending) {pending.remove(batch);} Events.warn("memory","queue_full",e);
      }
    });
    return true;
  }
  private void extract(Batch batch,List<Message> messages) {
    long user=batch.user(),now=System.currentTimeMillis();
    int claimed=db.update("""
        UPDATE user_memory_summary SET last_attempt=? WHERE user_id=? AND generation=? AND last_attempt<?
          AND EXISTS (SELECT 1 FROM studyflow_user_preferences WHERE user_id=? AND learning_memory_enabled=TRUE)
        """,now,user,batch.generation(),now-30000,user);
    if(claimed==0)return;
    var all=facts(user);
    var result=model.classify(user,EXTRACT,Map.of("messages",messages.stream().map(Message::text).toList(),"existing",all),batch.snapshot());
    if(!result.isArray() || result.size()>messages.size())throw ApiException.invalid("无效记忆提取结果");
    tx.executeWithoutResult(s->{
      var state=lock(user);
      if(!state.enabled() || state.generation()!=batch.generation())return;
      var seen=new HashSet<Integer>();int changes=0;
      for(var item:result) {
        String op=item.path("operation").asText(),label=item.path("category").asText();
        int i=item.path("index").asInt(-1);double confidence=item.path("confidence").asDouble();
        if(!Set.of("ADD","UPDATE").contains(op) || !item.path("index").isInt() || i<0 || i>=messages.size() || !seen.add(i)
            || !CATEGORIES.contains(label) || !item.path("confidence").isNumber() || confidence<0.85 || confidence>1)continue;
        var m=messages.get(i);
        if(!candidate(m.text()) || !m.text().matches(".*(我|本人|自己).*"))continue;
        if(REMEMBER.matcher(m.text()).find()) {
          // A classifier may confirm the submitted fact, never rewrite it or choose a replacement.
          var fact=new Message(statement(m.text()),m.conversation(),m.message());
          if(!op.equals("ADD") || item.hasNonNull("targetMemoryId") || !safe(fact.text()))continue;
          if(store(user,label,fact,"EXPLICIT",confidence,false))changes++;
          continue;
        }
        if(op.equals("UPDATE")) {
          var target=item.path("targetMemoryId");
          var old=all.stream().filter(f->target.isIntegralNumber() && f.id()==target.asLong() && f.source().equals("AUTO") && f.category().equals(label)).findFirst();
          if(old.isEmpty() || !m.text().matches(".*(改用|改为|现在|目前|不再).*"))continue;
          if(old.get().key().equals(key(m.text()))) {
            db.update("UPDATE user_memory SET content=?,confidence=?,source_conversation_id=?,source_message_id=?,updated_at=CURRENT_TIMESTAMP(3) WHERE user_id=? AND id=? AND status='ACTIVE' AND source_type='AUTO'",preview(m.text()),confidence,m.conversation(),m.message(),user,old.get().id());
          } else {
            if(!store(user,label,m,"AUTO",confidence,false))continue;
            forget(user,old.get().id());
          }
        } else if(!item.path("targetMemoryId").isNull() && item.has("targetMemoryId") || !store(user,label,m,"AUTO",confidence,false))continue;
        changes++;
      }
      if(changes>0)publish(user,false);
      Events.info("memory","extracted","count",changes);
    });
  }
}
