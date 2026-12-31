package com.studyflow.tasks;

import com.studyflow.logging.*;
import com.studyflow.notification.event.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.common.BusinessTime;
import com.studyflow.model.service.ModelService;
import com.studyflow.knowledge.service.KnowledgeService;
import com.studyflow.chat.service.ChatService;
import com.studyflow.chat.dto.ChatDtos.*;
import com.studyflow.knowledge.dto.KnowledgeRequests.Selection;
import com.studyflow.model.client.AiModelClient;
import com.studyflow.model.client.CallControl;
import com.studyflow.notification.listener.NotificationListener;
import jakarta.annotation.PreDestroy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@Service
public class ScheduledTaskService {
  private Clock clock=Clock.systemUTC();
  private static final Duration GRACE=Duration.ofMinutes(2);
  private final JdbcTemplate jdbc; private final ObjectMapper json; private final ModelService models;
  private final ExecutorService executor = Executors.newFixedThreadPool(4, r -> { Thread t=new Thread(r,"scheduled-task-executor"); t.setDaemon(true); return t; });
  private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(r -> { Thread t=new Thread(r,"scheduled-task-watchdog"); t.setDaemon(true); return t; });
  private final Semaphore slots = new Semaphore(4);
  private final Set<String> submitted = ConcurrentHashMap.newKeySet();
  private final NotificationListener notifications;
  private final KnowledgeService knowledge;
  private final ChatService chats;
  @org.springframework.beans.factory.annotation.Autowired private WeeklyReportService reports;
  @org.springframework.beans.factory.annotation.Autowired private com.studyflow.bot.BotService bots;
  private final com.studyflow.learning.LearningPreferences learning;
  public ScheduledTaskService(JdbcTemplate jdbc,ObjectMapper json,ModelService models,KnowledgeService knowledge,ChatService chats,com.studyflow.learning.LearningPreferences learning,NotificationListener notifications){
    this.learning=learning;
    this.jdbc=jdbc;this.json=json;this.models=models;this.knowledge=knowledge;this.chats=chats;this.notifications=notifications;
  }
  @PreDestroy void shutdown(){executor.shutdown();watchdog.shutdown();}

  private static final String LATEST_JOIN = """
      LEFT JOIN studyflow_task_execution_logs latest ON latest.execution_id=(
        SELECT l.execution_id FROM studyflow_task_execution_logs l WHERE l.task_id=t.id
        ORDER BY l.created_at DESC,l.execution_id DESC LIMIT 1)
      """;
  private static final String TASK_VIEW = "SELECT t.*, latest.started_at AS actual_last_at, latest.execution_status AS actual_last_status FROM studyflow_scheduled_tasks t "+LATEST_JOIN;
  private static final String ACTIVE_TASK = " WHERE t.user_id=? AND t.deleted_at IS NULL ";
  private String knowledgeAnswer(long user,Map<String,Object> task,String base,String model) {
    model=models.available(user,model).id();
    var library=knowledge.get(user,base);
    if(library.readyDocumentCount()==0) throw ApiException.invalid("知识库没有可用索引");
    String question=string(task,"prompt","").strip();
    if(question.isBlank() || question.length()>8000) throw ApiException.invalid("请输入有效的知识库任务指令");
    var conversation=chats.create(user,new ConversationRequest("复习 · "+library.name(),model,null,false));
    var reply=chats.scheduled(user,new CompletionRequest(conversation.id(),model,question,null,null,null,null,true,List.of(),new Selection(List.of(base),List.of(),false))).message();
    if(!reply.status().equals("completed")) throw new ApiException(502,"KNOWLEDGE_FAILED","知识库回答未完成，请检查对话记录");
    var result=new StringBuilder(reply.content());int i=0;
    for(var source:reply.citations()) result.append("\n[").append(++i).append("] ").append(source.documentName()).append(" · 片段 ").append(source.chunkIndex()+1);
    if(result.length()<=1000) return result.toString();
    int end=960;
    if(Character.isHighSurrogate(result.charAt(end-1))) end--;
    return result.substring(0,end)+"…（完整回答和来源请查看 AI 对话）";
  }

  public Map<String,Object> list(long user, String search, String type, String status, int page, int size) {
    validatePage(page,size); StringBuilder where=new StringBuilder(ACTIVE_TASK); List<Object> args=new ArrayList<>(List.of(user));
    if(search!=null&&!search.isBlank()){where.append(" AND (t.name LIKE ? OR t.description LIKE ?)");String q="%"+search.strip()+"%";args.add(q);args.add(q);}
    if(type!=null&&!type.isBlank()){where.append(" AND t.task_type=?");args.add(type);}
    if("enabled".equals(status)) where.append(" AND t.enabled=TRUE"); else if("paused".equals(status)) where.append(" AND t.schedule_status='PAUSED'"); else if("failed".equals(status)) where.append(" AND latest.execution_status IN ('FAILED','TIMEOUT')");
    long total=jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_scheduled_tasks t "+LATEST_JOIN+where,Long.class,args.toArray()); args.add((page-1)*size);args.add(size);
    List<Map<String,Object>> items=jdbc.query(TASK_VIEW+where+" ORDER BY t.created_at DESC,t.id DESC LIMIT ?,?",this::readView,args.toArray()).stream().map(this::view).toList();
    return Map.of("items",items,"total",total);
  }
    public Map<String,Object> get(long user,String id){
    var rows=jdbc.query(TASK_VIEW+ACTIVE_TASK+" AND t.id=?",this::readView,user,id);
        if(rows.isEmpty()) throw ApiException.missing();
        return view(rows.get(0));
    }
  @Transactional public Map<String,Object> changeReminder(long user,String id,Map<String,Object> expected,Map<String,Object> patch){
    var current=view(lock(user,id));
    if(!current.equals(expected)||!"reminder".equals(current.get("type"))||!List.of("in_app").equals(current.get("notificationChannels"))
        ||!Set.of("name","content","runTime").containsAll(patch.keySet()))throw ApiException.invalid("提醒已变化或超出授权范围，请重新确认");
    return persist(user,id,patch,false);
  }
  @Transactional public Map<String,Object> save(long user,String id,Map<String,Object> input){
    return persist(user,id,input,false);
  }
  @Transactional public Map<String,Object> authorizeReport(long user,WeeklyReportService.Grant grant,Instant first){
    var data=reports.schedule(grant);
    var end=first.atZone(ZoneId.of(grant.zone())).toLocalDate().plusWeeks(grant.runs()-1);
    data.put("endAt",end.toString());
    var row=persist(user,null,data,true);
    if(!first.toString().equals(row.get("nextRunAt")))throw ApiException.invalid("执行时间已变化，请重新确认");
    reports.grant(user,row.get("id").toString(),grant,end);
    return row;
  }
  private Map<String,Object> persist(long user,String id,Map<String,Object> input,boolean report){
    String taskId=id==null?UUID.randomUUID().toString():id;
    Map<String,Object> old=id==null?Map.of():lock(user,id);
    if("weekly_report".equals(old.get("type")))throw ApiException.invalid("修改周报须删除原任务并重新授权");
    Map<String,Object> merged=merge(old,input);
    if(id==null)reviewDefaults(user,merged);
    validate(merged);
    if(!Set.of("skip","catch_up").contains(string(merged,"missedRunPolicy","skip")))throw ApiException.invalid("错过执行策略无效");
    String timezone=taskZone(user,old);
    if(report&&!timezone.equals(input.get("timezone")))throw ApiException.invalid("账号时区已变化，请重新确认周报");
    merged.put("timezone",timezone);
    if(integer(merged,"retryIntervalMinutes",10)<1||integer(merged,"retryIntervalMinutes",10)>10080) throw ApiException.invalid("重试间隔应在 1 到 10080 分钟之间");
    var plan=plan(merged,old);
    String type=string(merged,"type","reminder"),schedule=string(merged,"scheduleType","daily");
    if(!report&&!Set.of("ai","knowledge","review","reminder","qqbot","custom").contains(type)) throw ApiException.invalid("任务类型无效");
    String modelId=string(merged,"modelConfigId","").strip();
    if(modelId.isEmpty() || !Set.of("ai","knowledge","review").contains(type)) modelId=null;
    if(modelId!=null||Set.of("ai","knowledge").contains(type)) {
      models.available(user,modelId);
    }
    if(Set.of("ai","knowledge").contains(type) && string(merged,"prompt","").isBlank()) throw ApiException.invalid("请填写任务指令");
    if(list(merged.get("notificationChannels")).contains("email")) {
      var settings=preferences.get(user);
      if(!settings.email()||settings.accountId()==null||settings.recipient()==null) throw ApiException.invalid("请先在通知设置中配置并启用邮件通知");
    }
    boolean enabled=bool(merged,"enabled",true);
    var scheduleConfig=plan.config();
    merged.put("modelConfigId",modelId);
    Map<String,Object> execution=new LinkedHashMap<>(merged);
    execution.keySet().retainAll(Set.of("knowledgeBaseId","prompt","systemPrompt","content","maxOutputTokens","temperature","outputFormat","notificationChannels","notificationCondition","allowConcurrent","missedRunPolicy","startAt","endAt","maxRuns","intervalValue","intervalUnit"));
    if("qqbot".equals(type)){
      if(string(merged,"content","").isBlank())throw ApiException.invalid("请填写要发送的 QQ 消息");
      var settings=preferences.get(user);
      String bot=bots.boundBot(user,string(old,"qqBotId",settings.qqBot()?settings.botId():""));
      String version=bots.boundVersion(user,bot);
      if(old.containsKey("qqVersion")&&!version.equals(old.get("qqVersion")))throw ApiException.invalid("本人 QQ 绑定已变更，请重新创建任务");
      execution.put("qqBotId",bot);
      execution.put("qqVersion",version);
    } else if(list(merged.get("notificationChannels")).contains("qqbot")&&!preferences.get(user).qqBot()){
      throw ApiException.invalid("请先在通知设置中启用 QQ Bot 通知");
    }
    String base=string(merged,"knowledgeBaseId","");
    if("knowledge".equals(type) || "ai".equals(type) && !base.isBlank()) {
      if(base.isBlank() || string(merged,"prompt","").isBlank())
        throw ApiException.invalid("请选择知识库并填写任务指令");
      knowledge.get(user,base);
    }
    Instant next=enabled?plan.next():null;
    if(write(execution).getBytes(java.nio.charset.StandardCharsets.UTF_8).length>65000 || string(merged,"description","").length()>1000) throw ApiException.invalid("任务内容或描述过长");
    if(id==null) jdbc.update("INSERT INTO studyflow_scheduled_tasks(id,user_id,name,description,task_type,schedule_type,cron_expression,schedule_config,timezone,execution_config,model_id,enabled,schedule_status,next_run_at,timeout_seconds,max_retries,retry_interval_seconds) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",taskId,user,string(merged,"name","未命名任务"),string(merged,"description",null),type,schedule,string(merged,"cronExpression",null),write(scheduleConfig),timezone,write(execution),string(merged,"modelConfigId",null),enabled,enabled?"ENABLED":"PAUSED",ts(next),integer(merged,"timeoutSeconds",120),integer(merged,"retryCount",0),integer(merged,"retryIntervalMinutes",10)*60);
    else jdbc.update("UPDATE studyflow_scheduled_tasks SET name=?,description=?,task_type=?,schedule_type=?,cron_expression=?,schedule_config=?,timezone=?,execution_config=?,model_id=?,enabled=?,schedule_status=?,next_run_at=?,timeout_seconds=?,max_retries=?,retry_interval_seconds=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=?",string(merged,"name","未命名任务"),string(merged,"description",null),type,schedule,string(merged,"cronExpression",null),write(scheduleConfig),timezone,write(execution),string(merged,"modelConfigId",null),enabled,enabled?"ENABLED":"PAUSED",ts(next),integer(merged,"timeoutSeconds",120),integer(merged,"retryCount",0),integer(merged,"retryIntervalMinutes",10)*60,id,user);
    Events.info("task",id==null?"task_created":"task_updated","taskId",taskId,"nextRunAt",next);
    if(next!=null) Events.info("task","schedule_registered","taskId",taskId,"scheduledAt",next);
    return get(user,taskId);
  }
  @org.springframework.beans.factory.annotation.Autowired private com.studyflow.notification.service.PreferenceService preferences;
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.transaction.support.TransactionTemplate transaction;
  private Map<String,Object> lock(long user,String id){
    var row=lockedTask(user,id);
    if(row.get("claimId")!=null||"RETRYING".equals(row.get("scheduleStatus"))) throw ApiException.invalid("任务正在执行或等待重试，请稍后操作");
    return row;
  }
  private Map<String,Object> lockedTask(long user,String id){
    return jdbc.query("SELECT * FROM studyflow_scheduled_tasks WHERE user_id=? AND id=? AND deleted_at IS NULL FOR UPDATE",this::row,user,id).stream().findFirst().orElseThrow(ApiException::missing);
  }
  @Transactional public void remove(long user,String id){
    if("weekly_report".equals(lock(user,id).get("type")))
      jdbc.update("UPDATE agent_authorization SET revoked_at=CURRENT_TIMESTAMP(3),recipient=NULL,account_id=NULL WHERE task_id=? AND user_id=?",id,user);
    jdbc.update("UPDATE studyflow_scheduled_tasks SET deleted_at=CURRENT_TIMESTAMP(3),enabled=FALSE,schedule_status='CANCELLED',next_run_at=NULL WHERE id=? AND user_id=?",id,user);
  }
  @Transactional public Map<String,Object> setEnabled(long user,String id,boolean enabled){
    var task=lockedTask(user,id);
    if(task.get("enabled").equals(enabled))return get(user,id);
    if(task.get("claimId")!=null){
      if(enabled)throw ApiException.invalid("任务仍在执行，请稍后恢复调度");
      jdbc.update("UPDATE studyflow_scheduled_tasks SET enabled=FALSE,next_run_at=NULL,schedule_status=CASE WHEN schedule_status='RUNNING' THEN 'RUNNING' ELSE 'PAUSED' END WHERE id=?",id);
      return get(user,id);
    }
    if(enabled&&"weekly_report".equals(task.get("type")))reports.verifyActive(user,id);
    Instant next=enabled?plan(task,task).next():null;
    jdbc.update("UPDATE studyflow_scheduled_tasks SET enabled=?,schedule_status=?,next_run_at=?,retry_attempt=0,scheduled_for=NULL,updated_at=CURRENT_TIMESTAMP(3) WHERE id=? AND user_id=?",enabled,enabled?"ENABLED":"PAUSED",ts(next),id,user);
    if(next!=null) Events.info("task","schedule_registered","taskId",id,"scheduledAt",next);
    return get(user,id);
  }
  public Map<String,Object> run(long user,String id){return run(user,id,null);}
  public Map<String,Object> run(long user,String id,String requestKey){
    if(requestKey!=null&&!requestKey.matches("[A-Za-z0-9_-]{1,64}"))throw ApiException.invalid("无效的请求标识");
    var result=transaction.execute(s->{
      var task=lockedTask(user,id);
      if(requestKey!=null){
        var existing=jdbc.queryForList("SELECT execution_id FROM studyflow_task_execution_logs WHERE task_id=? AND request_key=?",String.class,id,requestKey);
        if(!existing.isEmpty())return execution(user,existing.get(0));
      }
      if("weekly_report".equals(task.get("type")))throw ApiException.invalid("周报仅允许按授权时间执行");
      if(task.get("claimId")!=null||"RETRYING".equals(task.get("scheduleStatus")))throw ApiException.invalid("任务正在执行或等待重试，请勿重复提交");
      String job=Trace.id();
      jdbc.update("UPDATE studyflow_scheduled_tasks SET claim_id=?,claimed_at=CURRENT_TIMESTAMP(3) WHERE id=?",job,id);
      enqueue(task,job,job,"manual",0,null,clock.instant(),requestKey,Trace.capture().get("traceId"));
      return execution(user,job);
    });
    submitPending();
    return result;
  }
  private static final String LOGS="""
      SELECT l.*,t.timezone AS task_zone,COALESCE(l.task_type_snapshot,t.task_type) AS task_type,
        t.deleted_at,d.state AS email_state,d.sent_at AS email_sent,q.state AS qq_state,q.sent_at AS qq_sent,n.created_at AS notice_created
      FROM studyflow_task_execution_logs l
      JOIN studyflow_scheduled_tasks t ON t.id=l.task_id AND t.user_id=l.user_id
      LEFT JOIN studyflow_notification_delivery d ON d.message_id=l.notification_id AND d.channel='EMAIL'
      LEFT JOIN studyflow_notification_delivery q ON q.message_id=l.notification_id AND q.channel='QQ'
      LEFT JOIN studyflow_notifications n ON n.id=l.notification_id AND n.user_id=l.user_id
      WHERE l.user_id=?
      """;
  public List<Map<String,Object>> executions(long user,String search,String status){
    StringBuilder w=new StringBuilder(LOGS);List<Object>a=new ArrayList<>(List.of(user));
    if(search!=null&&!search.isBlank()){w.append(" AND l.task_name_snapshot LIKE ?");a.add("%"+search.strip()+"%");}
    if(status!=null&&!status.isBlank()){w.append(" AND l.execution_status=?");a.add(status.toUpperCase(Locale.ROOT));}
    return jdbc.query(w+" ORDER BY l.created_at DESC,l.execution_id DESC LIMIT 500",this::executionRow,a.toArray());
  }
  public Map<String,Object> execution(long user,String id){return jdbc.query(LOGS+" AND l.execution_id=?",this::executionRow,user,id).stream().findFirst().orElseThrow(ApiException::missing);}
  public List<Map<String,Object>> templates(long user){return jdbc.query("SELECT * FROM studyflow_task_templates WHERE (is_system=TRUE OR user_id=?) AND enabled=TRUE ORDER BY is_system DESC,name",(r,n)->{Map<String,Object>m=new LinkedHashMap<>();
    m.put("id",r.getString("id"));
    m.put("name",r.getString("name"));
    m.put("description",r.getString("description"));
    m.put("category",r.getString("category"));
    m.put("taskType",r.getString("task_type"));
    m.put("defaultConfig",merge(read(r.getString("default_schedule_config")),read(r.getString("default_execution_config"))));return m;},user);}
  private record Plan(Map<String,Object> config,Map<String,Object> rule,Instant next) {}
  private String taskZone(long user,Map<String,Object> old) {
    // A change of account preferences must not reschedule existing reminders.
    return old.isEmpty()?TaskScheduleCalculator.zone(learning.get(user).timezone()).getId():string(old,"timezone",BusinessTime.ZONE_ID);
  }
  private Plan plan(Map<String,Object> m,Map<String,Object> old){
    String type=string(m,"scheduleType","daily"),tz=string(m,"timezone",BusinessTime.ZONE_ID);
    if(tz.isBlank()||tz.length()>64) throw ApiException.invalid("请填写有效时区");
    TaskScheduleCalculator.zone(tz);
    int count=integer(old,"runCount",0);m.put("runCount",count);
    if(!type.equals("cron"))m.remove("cronExpression");
    if(!type.equals("interval")){m.remove("intervalValue");m.remove("intervalUnit");}
    if(type.equals("once")){
      m.put("maxRuns",1);m.remove("endAt");
      if(TaskScheduleCalculator.date(m.get("startAt"))==null)throw ApiException.invalid("请填写执行日期");
    }
    if(string(m,"maxRuns","").isBlank())m.remove("maxRuns");
    if(m.containsKey("maxRuns") && integer(m,"maxRuns",0)<=count)throw ApiException.invalid("已达执行上限，请增加最大执行次数或复制为新任务");
    var c=new LinkedHashMap<String,Object>();
    if(!Set.of("cron","interval").contains(type))c.put("runTime",string(m,"runTime","09:00"));
    switch(type){
      case "once" -> c.put("at",m.get("startAt"));
      case "weekly" -> c.put("weekdays",m.get("weekdays"));
      case "monthly" -> {int day=integer(m,"dayOfMonth",0);if(day<1||day>31)throw ApiException.invalid("每月日期应在 1 到 31 之间");c.put("dayOfMonth",day);}
      case "interval" -> {
        if(integer(m,"intervalValue",0)<1||integer(m,"intervalValue",0)>20000||!Set.of("minute","hour","day").contains(string(m,"intervalUnit","")))throw ApiException.invalid("请填写有效执行间隔");
        m.put("intervalSeconds",intervalSeconds(m));c.put("intervalSeconds",intervalSeconds(m));
      }
      case "cron" -> {if(string(m,"cronExpression","").length()>120)throw ApiException.invalid("Cron 表达式过长");}
      case "daily" -> {}
      default -> throw ApiException.invalid("调度类型无效");
    }
    var rule=dbTask(m,type,tz,c);rule.put("enabled",true);rule.remove("anchor");
    if(type.equals("interval")&&Objects.equals(old.get("intervalSeconds"),c.get("intervalSeconds"))&&old.get("nextRunAt")!=null)rule.put("anchor",old.get("nextRunAt"));
    Instant next=TaskScheduleCalculator.next(rule,clock.instant());
    if(next==null) throw ApiException.invalid(type.equals("once")?"执行时间必须晚于当前时间":"所选日期范围内没有可执行时间");
    if(next.getEpochSecond()>2147483647L)throw ApiException.invalid("执行时间超出数据库支持范围");
    return new Plan(c,rule,next);
  }
  private void reviewDefaults(long user,Map<String,Object> input){
    if(!"review".equals(input.get("type")))return;
    var p=learning.get(user);
    input.putIfAbsent("runTime",p.reviewTime());
  }
  public List<String> preview(long user,Map<String,Object> input){
    Map<String,Object> old=string(input,"id","").isBlank()?Map.of():rowOne(user,string(input,"id",""));
    if(!bool(input,"enabled",bool(old,"enabled",true))||Set.of("RUNNING","RETRYING","COMPLETED","FAILED").contains(string(old,"scheduleStatus","")))return List.of();
    var config=merge(old,input);
    config.put("timezone",taskZone(user,old));
    if(old.isEmpty())reviewDefaults(user,config);
    var plan=plan(config,old);
    if(plan.rule().get("schedule_type").equals("interval"))plan.rule().put("anchor",plan.next().toString());
    return TaskScheduleCalculator.preview(plan.rule(),plan.next().minusNanos(1),5).stream().map(Instant::toString).toList();
  }
  private Map<String,Object> rule(Map<String,Object> task){
    var result=dbTask(task,string(task,"scheduleType","daily"),string(task,"timezone","Asia/Shanghai"),task.get("scheduleConfig"));
    if("interval".equals(task.get("scheduleType")))result.put("anchor",task.get("nextRunAt"));
    return result;
  }
  // Legacy UTC writes on a Beijing session stored some wall-clock reminders eight hours early.
  // Only repair when the saved recurrence independently confirms the intended instant.
  private Instant reminderTime(Map<String,Object> task,Instant stored){
    if(!BusinessTime.ZONE_ID.equals(task.get("timezone")) || !"reminder".equals(task.get("type")) || !"ENABLED".equals(task.get("scheduleStatus"))
        || !Set.of("daily","weekly","monthly").contains(task.get("scheduleType")))return stored;
    Instant expected=TaskScheduleCalculator.next(rule(task),stored.minusNanos(1));
    return stored.plus(Duration.ofHours(8)).equals(expected)?expected:stored;
  }

  public record Reminder(String taskId,String title,Instant scheduledAt) {}

  public List<Reminder> reminders(long user,Instant start,Instant end){
    Instant now=clock.instant();
    if(!end.isAfter(now))return List.of();
    Instant from=start.isAfter(now)?start:now;
    List<Reminder> result=new ArrayList<>();
    for(var task:jdbc.query("SELECT t.* FROM studyflow_scheduled_tasks t"+ACTIVE_TASK+
        " AND t.task_type='reminder' AND t.enabled=TRUE AND t.schedule_status='ENABLED' AND t.next_run_at<?",this::row,user,ts(end))){
      // Show just the next occurrence per task, even for minute-by-minute schedules.
      var at=firstOccurrence(task,rule(task),from);
      if(at!=null && at.isBefore(end))result.add(new Reminder(task.get("id").toString(),task.get("name").toString(),at));
    }
    result.sort(Comparator.comparing(Reminder::scheduledAt).thenComparing(Reminder::taskId));
    return result;
  }

  private Instant firstOccurrence(Map<String,Object> task,Map<String,Object> rule,Instant from){
    Instant at=reminderTime(task,Instant.parse(task.get("nextRunAt").toString()));
    if(at.isBefore(from)&&task.get("maxRuns")==null)return TaskScheduleCalculator.next(rule,from.minusNanos(1));
    int remaining=integer(task,"maxRuns",Integer.MAX_VALUE)-integer(task,"runCount",0);
    for(int scanned=0;at!=null&&remaining-->0;scanned++){
      if(!at.isBefore(from))return at;
      if(scanned>=10000)throw ApiException.invalid("提醒次数过多，请缩小查询范围");
      at=TaskScheduleCalculator.next(rule,at);
    }
    return null;
  }

  public List<Map<String,Object>> calendar(long user,Instant from,Instant to){
    if(to.isBefore(from)||Duration.between(from,to).toDays()>93)throw ApiException.invalid("日历查询范围不能超过 93 天");
    List<Map<String,Object>> events=new ArrayList<>();
    for(var task:jdbc.query(TASK_VIEW+ACTIVE_TASK+" AND t.enabled=TRUE AND t.schedule_status='ENABLED' AND t.next_run_at<=?",this::readView,user,ts(to))){
      var rule=rule(task);
      Instant at=reminderTime(task,Instant.parse(task.get("nextRunAt").toString()));
      int remaining=integer(task,"maxRuns",Integer.MAX_VALUE)-integer(task,"runCount",0);
      if(at.isBefore(from)&&remaining==Integer.MAX_VALUE)at=TaskScheduleCalculator.next(rule,from.minusNanos(1));
      int scanned=0;
      while(at!=null&&!at.isAfter(to)&&remaining-->0){
        if(!at.isBefore(from))events.add(Map.of("date",at.atZone(TaskScheduleCalculator.zone((String)task.get("timezone"))).toLocalDate().toString(),"occurrenceAt",at.toString(),"task",view(task)));
        if(events.size()>1000||++scanned>10000)throw ApiException.invalid("日历事件数量过多，请缩小查询范围");
        at=TaskScheduleCalculator.next(rule,at);
      }
    }
    return events;
  }
  public Map<String,Object> statistics(long user){return jdbc.queryForObject("SELECT COUNT(*),COUNT(CASE WHEN t.enabled THEN 1 END),COUNT(CASE WHEN t.schedule_status='PAUSED' THEN 1 END),COUNT(CASE WHEN latest.execution_status IN ('FAILED','TIMEOUT') THEN 1 END) FROM studyflow_scheduled_tasks t "+LATEST_JOIN+ACTIVE_TASK,(rs,n)->Map.of("all",rs.getLong(1),"enabled",rs.getLong(2),"paused",rs.getLong(3),"failed",rs.getLong(4)),user);}

  private void enqueue(Map<String,Object> task,String job,String logical,String trigger,int retry,Instant scheduled,Instant available,String key,String trace){
    // Avoid rounding an immediately eligible job into the next millisecond in TIMESTAMP(3).
    Timestamp availableAt=new Timestamp(available.toEpochMilli());
    jdbc.update("""
        INSERT INTO studyflow_task_execution_logs
          (id,task_id,user_id,task_name_snapshot,task_type_snapshot,execution_id,scheduled_at,trigger_type,execution_status,retry_count,available_at,request_key,trace_id,logical_id,created_at)
        VALUES (?,?,?,?,?,?,?,?,'PENDING',?,?,?,?,?,?)
        """,Trace.id(),task.get("id"),task.get("userId"),task.get("name"),task.get("type"),job,ts(scheduled),trigger,retry,availableAt,key,trace,logical,ts(clock.instant()));
    Events.info("task","execution_queued","taskId",task.get("id"),"executionId",job,"trigger",trigger,"scheduledAt",scheduled,"retry",retry);
  }

  static boolean databaseClockAligned(JdbcTemplate jdbc,Instant applicationTime){
    // Read epoch seconds directly: CURRENT_TIMESTAMP can be decoded as a local DATETIME by JDBC.
    Instant db=Instant.ofEpochSecond(jdbc.queryForObject("SELECT UNIX_TIMESTAMP()",Long.class));
    if(Math.abs(db.getEpochSecond()-applicationTime.getEpochSecond())>30){
      Events.error("task","database_clock_mismatch",null,"scheduledAt",db,"startedAt",applicationTime);
      return false;
    }
    return true;
  }

  public void dispatchDue(){
    if(!databaseClockAligned(jdbc,Instant.now())){
      return;
    }
    recoverInterrupted();
    Instant now=clock.instant();
    for(var task:jdbc.query("SELECT * FROM studyflow_scheduled_tasks WHERE deleted_at IS NULL AND claim_id IS NULL AND enabled=TRUE AND next_run_at<=? AND schedule_status IN ('ENABLED','RETRYING') ORDER BY next_run_at LIMIT 100",this::row,ts(now))){
      try {transaction.executeWithoutResult(s->claimDue(lockedTask((long)task.get("userId"),task.get("id").toString()),now));}
      catch(RuntimeException e){Events.warn("task","claim_failed",e,"taskId",task.get("id"));}
    }
    submitPending();
  }

  private boolean expired(Map<String,Object> task,Instant now){
    LocalDate end=TaskScheduleCalculator.date(task.get("endAt"));
    return end!=null&&now.atZone(TaskScheduleCalculator.zone((String)task.get("timezone"))).toLocalDate().isAfter(end);
  }

  private void advance(Map<String,Object> task,Instant next,String reason){
    String state=!bool(task,"enabled",false)?"PAUSED":next!=null?"ENABLED":reason;
    jdbc.update("""
        UPDATE studyflow_scheduled_tasks SET next_run_at=?,enabled=?,schedule_status=?,claim_id=NULL,
          claimed_at=NULL,scheduled_for=NULL,retry_attempt=0,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?
        """,ts(next),next!=null,state,task.get("id"));
    Events.info("task","schedule_advanced","taskId",task.get("id"),"nextRunAt",next,"status",state);
  }

  // The task row stays locked until both the durable slot and its attempt are committed.
  private void claimDue(Map<String,Object> task,Instant now){
    if(task.get("claimId")!=null||task.get("nextRunAt")==null||!bool(task,"enabled",false)
        ||!Set.of("ENABLED","RETRYING").contains(task.get("scheduleStatus")))return;
    Instant due=Instant.parse(task.get("nextRunAt").toString());
    if(due.isAfter(now))return;
    int retry=integer(task,"retryAttempt",0);
    if(retry>0&&task.get("scheduledFor")==null){pauseOrphanRetry(task,retry);return;}
    Instant scheduled=retry==0?reminderTime(task,due):Instant.parse(task.get("scheduledFor").toString());
    if(retry==0&&!scheduled.equals(due)){
      Events.info("task","reminder_time_corrected","taskId",task.get("id"),"scheduledAt",scheduled);
      if(scheduled.isAfter(now)){advance(task,scheduled,"EXPIRED");return;}
      due=scheduled;
    }
    var slots=jdbc.queryForList("SELECT logical_id FROM studyflow_task_instances WHERE task_id=? AND scheduled_at=?",String.class,task.get("id"),ts(scheduled));
    if(retry>0&&slots.isEmpty()){pauseOrphanRetry(task,retry);return;}
    if(!slots.isEmpty()&&(retry==0||Boolean.TRUE.equals(jdbc.queryForObject("""
        SELECT EXISTS(SELECT 1 FROM studyflow_task_execution_logs WHERE task_id=? AND scheduled_at=?
          AND (retry_count>=? OR execution_status IN ('SUCCESS','TIMEOUT','SKIPPED','CANCELLED')))
        """,Boolean.class,task.get("id"),ts(scheduled),retry)))){
      Events.warn("task","duplicate_blocked",null,"taskId",task.get("id"),"executionId",slots.get(0),"scheduledAt",scheduled);
      var config=rule(task);config.put("anchor",scheduled.toString());
      advance(task,TaskScheduleCalculator.next(config,now),"COMPLETED");
      return;
    }
    String claim=Trace.id(),logical=slots.isEmpty()?claim:slots.get(0);
    if(slots.isEmpty())jdbc.update("INSERT INTO studyflow_task_instances(task_id,scheduled_at,logical_id) VALUES(?,?,?)",task.get("id"),ts(scheduled),logical);
    boolean late=due.plus(GRACE).isBefore(now);
    boolean compensate=late&&retry==0&&"catch_up".equals(task.get("missedRunPolicy"))&&!"weekly_report".equals(task.get("type"));
    String trigger=retry>0?"retry":compensate?"catch_up":"scheduled";
    enqueue(task,claim,logical,trigger,retry,scheduled,now,null,Trace.id());
    boolean exhausted=integer(task,"runCount",0)>=integer(task,"maxRuns",Integer.MAX_VALUE);
    if(exhausted||expired(task,now)||!TaskScheduleCalculator.allowedDay(task,now)||late&&!compensate){
      skip(task,claim,now,scheduled,exhausted?"COMPLETED":"EXPIRED");return;
    }
    jdbc.update("UPDATE studyflow_scheduled_tasks SET claim_id=?,claimed_at=?,scheduled_for=?,schedule_status='RUNNING',next_run_at=NULL WHERE id=?",claim,ts(now),ts(scheduled),task.get("id"));
  }

  private void pauseOrphanRetry(Map<String,Object> task,int retry){
    Events.warn("task","retry_without_slot",null,"taskId",task.get("id"),"retryCount",retry);
    advance(task,null,"PAUSED");
  }

  private void skip(Map<String,Object> task,String job,Instant now,Instant scheduled,String terminal){
    boolean cancelled=!bool(task,"enabled",false);
    if(jdbc.update("UPDATE studyflow_task_execution_logs SET execution_status=?,finished_at=?,notification_result='SKIPPED',error_message=? WHERE execution_id=? AND execution_status='PENDING'",
        cancelled?"CANCELLED":"SKIPPED",ts(now),cancelled?"调度已暂停":"已错过执行窗口或达到计划上限",job)!=1)return;
    var config=rule(task);config.put("anchor",scheduled.toString());
    advance(task,TaskScheduleCalculator.next(config,now),terminal);
    Events.info("task","execution_skipped","taskId",task.get("id"),"executionId",job,"scheduledAt",scheduled);
  }

  private void recoverInterrupted(){
    // Pending rows have not invoked any executor. Running rows may have external effects.
    var cutoff=ts(clock.instant().minusSeconds(120));
    for(var claim:jdbc.queryForList("""
        SELECT t.claim_id FROM studyflow_scheduled_tasks t JOIN studyflow_task_execution_logs l ON l.execution_id=t.claim_id
        WHERE t.claimed_at<? AND l.trace_id IS NOT NULL AND l.execution_status IN ('RUNNING','TIMEOUT')
        """,String.class,cutoff)){
      transaction.executeWithoutResult(s->{
        if(jdbc.update("UPDATE studyflow_scheduled_tasks SET enabled=FALSE,schedule_status='PAUSED',next_run_at=NULL,claim_id=NULL,claimed_at=NULL,scheduled_for=NULL,retry_attempt=0 WHERE claim_id=? AND claimed_at<?",claim,cutoff)!=1)return;
        var now=clock.instant();
        var started=jdbc.queryForObject("SELECT started_at FROM studyflow_task_execution_logs WHERE execution_id=?",Timestamp.class,claim);
        jdbc.update("UPDATE studyflow_task_execution_logs SET execution_status='FAILED',finished_at=?,duration_ms=?,error_code='WORKER_INTERRUPTED',error_message='执行进程中断，结果不确定；已暂停调度，未自动重试' WHERE execution_id=? AND execution_status='RUNNING'",
            ts(now),started==null?null:Math.max(0,Duration.between(started.toInstant(),now).toMillis()),claim);
        Events.warn("task","stale_claim",null,"executionId",claim);
      });
    }
    // Compatibility with claims made before V34, including claims without a log row.
    var legacyCutoff=ts(clock.instant().minusSeconds(3900));
    transaction.executeWithoutResult(s->{
      var stale=jdbc.queryForList("SELECT t.claim_id FROM studyflow_scheduled_tasks t WHERE t.schedule_status='RUNNING' AND t.claimed_at<? AND NOT EXISTS (SELECT 1 FROM studyflow_task_execution_logs l WHERE l.execution_id=t.claim_id AND l.trace_id IS NOT NULL) FOR UPDATE",String.class,legacyCutoff);
      for(String claim:stale){
        Events.warn("task","stale_claim",null,"executionId",claim);
        jdbc.update("UPDATE studyflow_task_execution_logs SET execution_status='FAILED',finished_at=CURRENT_TIMESTAMP,error_message='执行进程中断' WHERE execution_id=? AND execution_status='RUNNING'",claim);
        jdbc.update("UPDATE studyflow_scheduled_tasks SET enabled=FALSE,schedule_status='PAUSED',claim_id=NULL,claimed_at=NULL,scheduled_for=NULL,retry_attempt=0 WHERE claim_id=?",claim);
      }
    });
  }

  private record Job(String id,String taskId,long user,String trigger,int retry,Instant scheduled,String trace,String logical,Instant available) {}
  private void submitPending(){
    if(slots.availablePermits()==0)return;
    for(var job:jdbc.query("""
        SELECT l.execution_id,l.task_id,l.user_id,l.trigger_type,l.retry_count,l.scheduled_at,l.trace_id,COALESCE(l.logical_id,l.execution_id),l.available_at
        FROM studyflow_task_execution_logs l JOIN studyflow_scheduled_tasks t ON t.id=l.task_id AND t.claim_id=l.execution_id
        WHERE l.execution_status='PENDING' AND l.available_at<=?
        ORDER BY l.available_at,l.execution_id LIMIT 16
        """,(r,n)->new Job(r.getString(1),r.getString(2),r.getLong(3),r.getString(4),r.getInt(5),
        r.getTimestamp(6)==null?null:r.getTimestamp(6).toInstant(),r.getString(7),r.getString(8),r.getTimestamp(9).toInstant()),ts(clock.instant()))){
      if(!submitted.add(job.id()))continue;
      if(!slots.tryAcquire()){submitted.remove(job.id());break;}
      try{
        executor.execute(()->{
          try(var scope=Trace.use(Map.of("traceId",job.trace(),"taskId",job.taskId(),"executionId",job.id()))){
            execute(job);
          }catch(RuntimeException e){Events.error("task","worker_failed",e,"executionId",job.id());}
          finally{ slots.release();submitted.remove(job.id()); }
        });
      }catch(RejectedExecutionException e){ slots.release();submitted.remove(job.id()); }
    }
  }

  private void execute(Job job){
    Instant started=clock.instant();
    var task=transaction.execute(s->{
      var row=lockedTask(job.user(),job.taskId());
      if(!job.id().equals(row.get("claimId")))return null;
      if(job.scheduled()!=null&&(!bool(row,"enabled",false)||expired(row,started)||!TaskScheduleCalculator.allowedDay(row,started)||
          ("scheduled".equals(job.trigger())?job.scheduled():job.available()).plus(GRACE).isBefore(started))){
        skip(row,job.id(),started,job.scheduled(),"EXPIRED");return null;
      }
      if(jdbc.update("UPDATE studyflow_task_execution_logs SET started_at=?,execution_status='RUNNING' WHERE execution_id=? AND execution_status='PENDING'",ts(started),job.id())!=1)return null;
      jdbc.update("UPDATE studyflow_scheduled_tasks SET claimed_at=? WHERE id=?",ts(started),job.taskId());
      return row;
    });
    if(task==null)return;
    Trace.bind("userId",job.user());
    Events.info("task","execution_started","trigger",job.trigger(),"retry",job.retry(),"scheduledAt",job.scheduled(),"startedAt",started);
    var control=new CallControl();
    int limit=integer(task,"timeoutSeconds",120);
    var heartbeat=watchdog.scheduleAtFixedRate(Trace.wrap(()->{
      try {jdbc.update("UPDATE studyflow_scheduled_tasks SET claimed_at=? WHERE id=? AND claim_id=?",ts(clock.instant()),job.taskId(),job.id());}
      catch(RuntimeException e){Events.warn("task","heartbeat_failed",e);}
    }),20,20,TimeUnit.SECONDS);
    var deadline=watchdog.schedule(Trace.wrap(()->{
      try{ markTimeout(job,started,limit); }finally{ control.expire(); }
    }),limit,TimeUnit.SECONDS);
    String output=null,code=null,message=null;
    try { output=perform(task,job,control); }
    catch(Exception e){
      code=e instanceof ApiException a?a.code():"EXECUTION_ERROR";
      message=e instanceof ApiException?e.getMessage():"任务执行失败";
      Events.error("task","execution_failed",e,"retry",job.retry());
    }
    try{
      if(!clock.instant().isBefore(started.plusSeconds(limit))) markTimeout(job,started,limit);
      try { finish(task,job,started,output,code,message); }
      catch(org.springframework.dao.DataAccessException e){
        // A reminder is committed with its result; if either write fails, neither is successful.
        Events.error("task","result_persistence_failed",e);
        finish(task,job,started,null,"RESULT_PERSISTENCE_FAILED","任务结果未能持久化");
      }
    }finally{deadline.cancel(false);heartbeat.cancel(false);}
  }

  private void markTimeout(Job job,Instant started,int limit){
    var now=clock.instant();
    if(jdbc.update("UPDATE studyflow_task_execution_logs SET execution_status='TIMEOUT',finished_at=?,duration_ms=?,error_code='TIMEOUT',error_message=? WHERE execution_id=? AND execution_status='RUNNING'",
        ts(now),Duration.between(started,now).toMillis(),"执行超过 "+limit+" 秒，外部操作结果可能不确定，不自动重试",job.id())==1)
      Events.warn("task","execution_timeout",null,"ms",Duration.between(started,now).toMillis(),"retry",job.retry());
  }

  private String perform(Map<String,Object> task,Job job,CallControl control){
    long user=job.user();
    String type=String.valueOf(task.get("type"));String result;
    if("reminder".equals(type)){result=string(task,"content",string(task,"description","学习提醒"));if(result.isBlank())result="学习提醒";}
    else if("ai".equals(type) || "knowledge".equals(type)){String model=string(task,"modelConfigId",null);
    String base=string(task,"knowledgeBaseId","");
    if(!base.isBlank() || "knowledge".equals(type)) result=knowledgeAnswer(user,task,base,model);
    else {
    var config=models.available(user,model);
    var provider=models.chatProvider(user,config);
    String prompt=string(task,"systemPrompt","")+"\n"+string(task,"prompt",string(task,"content","请根据我的学习目标生成学习建议。"));var output=models.client(provider).chat(provider,new AiModelClient.ChatInput(config.modelId(),List.of(new AiModelClient.Turn("user",prompt)),config.temperature(),config.topP(),config.maxOutputTokens()==null?2048:config.maxOutputTokens()),control);result=output.content();}
    if(result==null||result.isBlank())throw new ApiException(502,"EMPTY_MODEL_RESPONSE","模型未返回任务结果");
    } else if("weekly_report".equals(type)){
      if(!"scheduled".equals(job.trigger())||job.retry()!=0||job.scheduled()==null)throw ApiException.invalid("周报不支持手动执行或重发");
      result=reports.execute(user,job.taskId(),job.id(),job.scheduled());
    } else if("qqbot".equals(type)) {
      if(!task.containsKey("qqVersion"))throw ApiException.invalid("请先编辑并保存任务，确认本人 QQ 绑定");
      bots.sendBound(user,string(task,"qqBotId",""),string(task,"qqVersion",""),string(task,"content",""));
      result="QQ 官方接口已接受发送请求，不代表收件人已读";
    }
    else throw new ApiException(503,"TASK_EXECUTOR_UNAVAILABLE","该任务类型尚无可用的学习数据执行器");
    return result;
  }
  private record Finish(String status,boolean retry,String reminderId) {}
  private void finish(Map<String,Object> task,Job job,Instant started,String output,String code,String message){
    Instant now=clock.instant();
    long delay=60L*Math.max(1,integer(task,"retryIntervalMinutes",10));
    var outcome=transaction.execute(s->{
      var live=lockedTask(job.user(),job.taskId());
      if(!job.id().equals(live.get("claimId")))return null;
      String status=code==null?"SUCCESS":"FAILED";
      int retry=job.retry();
      Instant scheduled=job.scheduled();
      if(jdbc.update("UPDATE studyflow_task_execution_logs SET finished_at=?,duration_ms=?,execution_status=?,result_summary=?,error_code=?,error_message=? WHERE execution_id=? AND execution_status='RUNNING'",
          ts(now),Duration.between(started,now).toMillis(),status,shorten(output),code,shorten(message),job.id())!=1){
        status=jdbc.queryForObject("SELECT execution_status FROM studyflow_task_execution_logs WHERE execution_id=?",String.class,job.id());
        if(!"TIMEOUT".equals(status))return null;
      }
      String reminderId=null;
      if("SUCCESS".equals(status)&&"reminder".equals(task.get("type"))){
        reminderId=notifications.createReminder(notice(task,job,NoticeKind.REMINDER,output)).messageId();
        recordNotification(job.id(),"STAGED",reminderId);
      }
      boolean enabled=bool(live,"enabled",true);
      boolean again="FAILED".equals(status)&&!"qqbot".equals(task.get("type"))&&!"weekly_report".equals(task.get("type"))&&
          !"RESULT_PERSISTENCE_FAILED".equals(code)&&retry<Math.min(5,integer(task,"retryCount",0))&&(scheduled==null||enabled&&!expired(task,now.plusSeconds(delay)));
      var result=new Finish(status,again,reminderId);
      if(!again)notify(task,job,result,code,output);
      if(scheduled==null){
        String nextJob=again?Trace.id():null;
        if(again)enqueue(task,nextJob,job.logical(),"manual",retry+1,null,now.plusSeconds(delay),null,job.trace());
        jdbc.update("UPDATE studyflow_scheduled_tasks SET last_run_at=?,last_run_status=?,claim_id=?,claimed_at=? WHERE id=?",ts(started),status,nextJob,again?ts(now):null,job.taskId());
        return result;
      }
      int count=integer(task,"runCount",0)+(again?0:1);
      var rule=rule(task);rule.put("runCount",count);rule.put("anchor",scheduled.toString());
      Instant next=!enabled?null:again?now.plusSeconds(delay):"once".equals(task.get("scheduleType"))?null:TaskScheduleCalculator.next(rule,now.isBefore(scheduled)?scheduled:now);
      String state=!enabled?"PAUSED":again?"RETRYING":next!=null?"ENABLED":expired(task,now)?"EXPIRED":"COMPLETED";
      jdbc.update("UPDATE studyflow_scheduled_tasks SET last_run_at=?,last_run_status=?,run_count=?,retry_attempt=?,next_run_at=?,enabled=?,schedule_status=?,claim_id=NULL,claimed_at=NULL,scheduled_for=?,updated_at=CURRENT_TIMESTAMP(3) WHERE id=?",
          ts(started),status,count,again?retry+1:0,ts(next),next!=null,state,again?ts(scheduled):null,job.taskId());
      if(next!=null)Events.info("task",again?"retry_registered":"schedule_registered","scheduledAt",next,"retry",again?retry+1:0);
      return result;
    });
    if(outcome==null)return;
    Events.info("task","execution_finished","ms",Duration.between(started,now).toMillis(),"result",outcome.status(),"retry",job.retry(),"trigger",job.trigger(),"retryPlanned",outcome.retry());
  }
  private void recordNotification(String job,String status,String messageId){
    jdbc.update("UPDATE studyflow_task_execution_logs SET notification_result=?,notification_id=? WHERE execution_id=?",status,messageId,job);
  }
  private void notify(Map<String,Object> task,Job job,Finish result,String code,String output) {
    boolean success="SUCCESS".equals(result.status());
    String condition=string(task,"notificationCondition","always");
    try {
      if(condition.equals(success?"failure":"success")){
        if(result.reminderId()==null)recordNotification(job.id(),"SKIPPED",null);
        return;
      }
      NotificationListener.Staging staged;
      if(result.reminderId()!=null)staged=notifications.stageReminderChannels(notice(task,job,NoticeKind.REMINDER,output),result.reminderId());
      else{
        NoticeKind kind=success?NoticeKind.TASK_SUCCESS:NoticeKind.TASK_FAILURE;
        if(code!=null&&Set.of("UPSTREAM_HTTP_401","UPSTREAM_HTTP_403","UNAUTHORIZED").contains(code))kind=NoticeKind.TASK_AUTH;
        if(!success){
          var last=jdbc.queryForList("SELECT execution_status FROM studyflow_task_execution_logs WHERE task_id=? AND user_id=? AND finished_at IS NOT NULL ORDER BY finished_at DESC LIMIT 3",String.class,job.taskId(),job.user());
          if(last.size()==3&&last.stream().allMatch("FAILED"::equals))kind=NoticeKind.TASK_REPEATED;
        }
        staged=notifications.stage(notice(task,job,kind,null));
      }
      recordNotification(job.id(),staged.status(),staged.messageId());
    }catch(RuntimeException e){
      Events.warn("task","notification_failed",e);
      recordNotification(job.id(),"STAGING_FAILED",result.reminderId());
    }
  }
  private Notice notice(Map<String,Object> task,Job job,NoticeKind kind,String output){
    var channels=new HashSet<String>();
    for(Object channel:list(task.getOrDefault("notificationChannels",List.of("in_app"))))channels.add(String.valueOf(channel));
    if("qqbot".equals(task.get("type")))channels.remove("qqbot");
    String label=string(task,"name","")+(output==null?"":" · "+output);
    return new Notice(job.user(),kind,job.taskId(),job.logical(),clock.instant(),label,channels);
  }
  private static String shorten(String value){return value==null||value.length()<=1000?value:value.substring(0,Character.isHighSurrogate(value.charAt(999))?999:1000);}
  private Map<String,Object> row(ResultSet r,int n)throws SQLException{Map<String,Object>m=new LinkedHashMap<>();
    // Execution options must not override the owner, schedule or task identity.
    m.putAll(read(r.getString("execution_config")));
    m.put("id",r.getString("id"));
    m.put("userId",r.getLong("user_id"));
    m.put("name",r.getString("name"));
    m.put("description",r.getString("description"));
    m.put("type",r.getString("task_type"));
    m.put("scheduleType",r.getString("schedule_type"));
    m.put("cronExpression",r.getString("cron_expression"));
    m.put("timezone",r.getString("timezone"));
    m.put("enabled",r.getBoolean("enabled"));
    m.put("scheduleStatus",r.getString("schedule_status"));
    m.put("claimId",r.getString("claim_id"));
    m.put("runCount",r.getInt("run_count"));m.put("retryAttempt",r.getInt("retry_attempt"));
    m.put("scheduledFor",instant(r.getTimestamp("scheduled_for")));
    m.put("nextRunAt",instant(r.getTimestamp("next_run_at")));
    m.put("lastRunAt",instant(r.getTimestamp("last_run_at")));
    m.put("lastRunStatus",lower(r.getString("last_run_status")));
    m.put("timeoutSeconds",r.getInt("timeout_seconds"));
    m.put("retryCount",r.getInt("max_retries"));
    m.put("retryIntervalMinutes",r.getInt("retry_interval_seconds")/60);
    m.put("createdAt",instant(r.getTimestamp("created_at")));
    m.put("updatedAt",instant(r.getTimestamp("updated_at")));
    m.put("scheduleConfig",read(r.getString("schedule_config")));
    m.put("runTime",string(read(r.getString("schedule_config")),"runTime","09:00"));
    m.put("weekdays",read(r.getString("schedule_config")).get("weekdays"));
    m.put("dayOfMonth",read(r.getString("schedule_config")).get("dayOfMonth"));
    m.put("intervalSeconds",read(r.getString("schedule_config")).get("intervalSeconds"));
    m.put("modelConfigId",r.getString("model_id"));return m;}
  private Map<String,Object> readView(ResultSet r,int n)throws SQLException{
    var task=row(r,n);
    task.put("lastRunAt",instant(r.getTimestamp("actual_last_at")));
    task.put("lastRunStatus",lower(r.getString("actual_last_status")));
    return task;
  }
  private Map<String,Object> rowOne(long user,String id){return jdbc.query("SELECT * FROM studyflow_scheduled_tasks WHERE user_id=? AND id=? AND deleted_at IS NULL",this::row,user,id).stream().findFirst().orElseThrow(ApiException::missing);}
  private Map<String,Object> view(Map<String,Object> m){Map<String,Object>v=new LinkedHashMap<>(m);v.remove("qqVersion");v.remove("qqBotId");v.remove("userId");v.remove("claimId");v.remove("scheduleConfig");v.put("notificationChannels",list(m.get("notificationChannels")));v.put("notificationCondition",string(m,"notificationCondition","always"));v.put("allowConcurrent",bool(m,"allowConcurrent",false));v.put("missedRunPolicy",string(m,"missedRunPolicy","skip"));return v;}
  private Map<String,Object> executionRow(ResultSet r,int n)throws SQLException{Map<String,Object>m=new LinkedHashMap<>();
    m.put("id",r.getString("execution_id"));
    m.put("taskId",r.getString("task_id"));
    m.put("taskName",r.getString("task_name_snapshot"));
    m.put("timezone",Objects.requireNonNullElse(r.getString("task_zone"),BusinessTime.ZONE_ID));
    m.put("taskType",r.getString("task_type"));
    m.put("status",lower(r.getString("execution_status")));
    m.put("triggerType",lower(r.getString("trigger_type")));
    m.put("logicalId",r.getString("logical_id"));
    m.put("traceId",r.getString("trace_id"));
    m.put("createdAt",instant(r.getTimestamp("created_at")));
    m.put("scheduledAt",instant(r.getTimestamp("scheduled_at")));
    m.put("notificationId",r.getString("notification_id"));
    m.put("notificationResult",r.getString("notification_result"));
    m.put("notificationCreatedAt",instant(r.getTimestamp("notice_created")));
    m.put("emailState",r.getString("email_state"));m.put("emailSentAt",instant(r.getTimestamp("email_sent")));
    m.put("qqState",r.getString("qq_state"));m.put("qqSentAt",instant(r.getTimestamp("qq_sent")));
    m.put("startedAt",instant(r.getTimestamp("started_at")));
    m.put("finishedAt",instant(r.getTimestamp("finished_at")));
    m.put("duration",r.getObject("duration_ms",Long.class));
    m.put("retryCount",r.getInt("retry_count"));
    m.put("output",r.getString("result_summary"));
    m.put("errorMessage",r.getString("error_message"));return m;}
  private Map<String,Object> executionView(Map<String,Object>m){return m;}
  private Map<String,Object> dbTask(Map<String,Object>m,String schedule,String timezone,Object config){Map<String,Object>t=new HashMap<>(m);Map<String,Object>c=config instanceof Map<?,?>?(Map<String,Object>)config:Map.of();t.put("enabled",bool(m,"enabled",true));t.put("schedule_type",schedule);t.put("timezone",timezone);t.put("run_time",string(m,"runTime",string(c,"runTime","09:00")));t.put("weekdays",m.getOrDefault("weekdays",c.get("weekdays")));t.put("day_of_month",m.getOrDefault("dayOfMonth",c.get("dayOfMonth")));t.put("interval_seconds",m.getOrDefault("intervalSeconds",intervalSeconds(m)));t.put("cron_expression",m.get("cronExpression"));t.put("at",c.get("at"));return t;}
  private int intervalSeconds(Map<String,Object>m){int value=integer(m,"intervalValue",1);String unit=string(m,"intervalUnit","hour");return value*("minute".equals(unit)?60:"day".equals(unit)?86400:3600);}
  private void validate(Map<String,Object>m){String name=string(m,"name","");if(name.isBlank()||name.length()>160)throw ApiException.invalid("任务名称不能为空且不能超过 160 个字符");String schedule=string(m,"scheduleType","daily");if(!Set.of("once","interval","daily","weekly","monthly","cron").contains(schedule))throw ApiException.invalid("调度类型无效");if("cron".equals(schedule))TaskScheduleCalculator.validateCron(string(m,"cronExpression",null));if(integer(m,"timeoutSeconds",120)<1||integer(m,"timeoutSeconds",120)>3600)throw ApiException.invalid("超时时间应在 1 到 3600 秒之间");if(integer(m,"retryCount",0)<0||integer(m,"retryCount",0)>5)throw ApiException.invalid("重试次数应在 0 到 5 次之间");}
  private void validatePage(int p,int s){if(p<1||p>10000||s<1||s>100)throw ApiException.invalid("分页参数无效");}
  private String write(Object o){try{return json.writeValueAsString(o);}catch(JsonProcessingException e){throw new IllegalStateException(e);}}
  private Map<String,Object> read(String s){try{return s==null||s.isBlank()?new LinkedHashMap<>():json.readValue(s,new TypeReference<>(){});}catch(Exception e){Events.warn("task","config_fallback",e);return new LinkedHashMap<>();}}
  private Map<String,Object> merge(Map<String,Object>a,Map<String,Object>b){Map<String,Object>m=new LinkedHashMap<>(a);
    m.putAll(b);return m;}
  private static Timestamp ts(Instant i){return i==null?null:Timestamp.from(i);} private static String instant(Timestamp t){return t==null?null:t.toInstant().toString();} private static String lower(String s){return s==null?null:s.toLowerCase(Locale.ROOT);} private static String string(Map<String,Object>m,String k,String d){Object v=m.get(k);return v==null?d:String.valueOf(v);} private static boolean bool(Map<String,Object>m,String k,boolean d){Object v=m.get(k);return v==null?d:Boolean.parseBoolean(String.valueOf(v));} private static int integer(Map<String,Object>m,String k,int d){try{return Integer.parseInt(String.valueOf(m.getOrDefault(k,d)));}catch(Exception e){return d;}} private static List<?> list(Object v){return v instanceof List<?> l?l:List.of();}
}
