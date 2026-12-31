package com.studyflow.tasks;

import com.studyflow.common.ApiException;
import com.studyflow.learning.LearningPreferences;
import com.studyflow.mail.MailDtos;
import com.studyflow.mail.MailService;
import com.studyflow.notes.NoteService;
import com.studyflow.workspace.service.WorkspaceService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;

@Service
public class WeeklyReportService {
  private final JdbcTemplate jdbc;
  private final WorkspaceService workspace;
  private final NoteService notes;
  private final MailService mail;
  private final LearningPreferences preferences;

  public WeeklyReportService(JdbcTemplate jdbc,WorkspaceService workspace,NoteService notes,MailService mail,LearningPreferences preferences){
    this.jdbc=jdbc;this.workspace=workspace;this.notes=notes;this.mail=mail;this.preferences=preferences;
  }

  public record Grant(String zone,String time,int runs,Long account,String recipient){
    public String scope(){
      return "每周日读取本周学习统计和至多 10 条更新笔记的标题、摘要，生成并保存周报，按设置站内通知"
          +(account==null?"，不发送邮件":"，通过所选邮箱发送至该邮箱本人");
    }
  }
  public Grant prepare(long user,String time,int runs,Long account){
    if(runs<1||runs>12||!time.matches("(?:[01]\\d|2[0-3]):[0-5]\\d"))throw ApiException.invalid("请明确周日执行时间 HH:mm 和授权次数（1 至 12 次）");
    String recipient=null;
    if(account!=null){
      var from=mail.account(user,account);
      recipient=from.emailAddress();
      if(!"connected".equalsIgnoreCase(from.connectionStatus())||recipient==null||recipient.length()>254||!recipient.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+"))
        throw ApiException.invalid("请选择已连接且地址有效的邮箱");
    }
    return new Grant(preferences.get(user).timezone(),time,runs,account,recipient);
  }
  public Map<String,Object> schedule(Grant g){
    return new LinkedHashMap<>(Map.of("type","weekly_report","name","学习周报","description",g.scope(),"scheduleType","weekly",
        "weekdays",List.of(7),"timezone",g.zone(),"runTime",g.time(),"notificationChannels",List.of("in_app"),"maxRuns",g.runs(),"retryCount",0));
  }
  void grant(long user,String id,Grant g,LocalDate end){
    verify(user,g);
    jdbc.update("""
        INSERT INTO agent_authorization(task_id,user_id,scope,timezone,run_time,max_runs,account_id,recipient,valid_until)
        VALUES(?,?,?,?,?,?,?,?,?)
        """,id,user,g.scope(),g.zone(),g.time(),g.runs(),g.account(),g.recipient(),Timestamp.from(end.plusDays(1).atStartOfDay(ZoneId.of(g.zone())).toInstant()));
  }
  private void verify(long user,Grant g){
    if(!g.equals(prepare(user,g.time(),g.runs(),g.account())))throw ApiException.invalid("时区或邮箱已变化，请重新授权");
  }
  private Grant active(long user,String id){
    var grant=jdbc.query("""
        SELECT a.* FROM agent_authorization a JOIN studyflow_scheduled_tasks t ON t.id=a.task_id AND t.user_id=a.user_id
        WHERE a.user_id=? AND a.task_id=? AND a.revoked_at IS NULL AND a.valid_until>CURRENT_TIMESTAMP(3)
        AND t.task_type='weekly_report' AND t.schedule_type='weekly' AND t.run_count<a.max_runs AND t.timezone=a.timezone
        """,(r,n)->new Grant(r.getString("timezone"),r.getString("run_time"),r.getInt("max_runs"),r.getObject("account_id",Long.class),r.getString("recipient")),
        user,id).stream().findFirst().orElseThrow(()->ApiException.invalid("周报未授权或已过期"));
    verify(user,grant);
    return grant;
  }
  void verifyActive(long user,String id){active(user,id);}
  String execute(long user,String id,String claim,Instant due){
    return execute(user,id,claim,due,Clock.systemUTC());
  }
  String execute(long user,String id,String claim,Instant due,Clock clock){
    var grant=active(user,id);
    var zone=ZoneId.of(grant.zone());var now=clock.instant();var today=now.atZone(zone).toLocalDate();
    if(today.getDayOfWeek()!=DayOfWeek.SUNDAY||due.isAfter(now)||!due.equals(today.atTime(LocalTime.parse(grant.time())).atZone(zone).toInstant()))
      throw ApiException.invalid("不在授权的周报时间内，不跨日补发");
    // Consume before side effects. An interrupted send must not be replayed.
    if(jdbc.update("""
        UPDATE agent_authorization SET last_occurrence=? WHERE task_id=? AND user_id=? AND revoked_at IS NULL
        AND valid_until>? AND (last_occurrence IS NULL OR last_occurrence<?)
        AND EXISTS (SELECT 1 FROM studyflow_scheduled_tasks WHERE id=? AND user_id=? AND enabled=TRUE
          AND schedule_status='RUNNING' AND claim_id=? AND scheduled_for=?)
        """,Timestamp.from(due),id,user,Timestamp.from(now),Timestamp.from(due),id,user,claim,Timestamp.from(due))!=1)
      throw ApiException.invalid("该期周报已处理或授权失效");
    var stats=workspace.statistics(user,now.atZone(zone));
    var monday=today.with(DayOfWeek.MONDAY);
    String title="学习周报 · "+monday+" 至 "+today;
    var body=new StringBuilder("本周学习时长：").append(stats.weekSeconds()/60).append(" 分钟\n已完成任务：").append(stats.weekCompleted())
        .append("，计划任务：").append(stats.weekPlanned()).append("\n连续学习：").append(stats.streak()).append(" 天\n\n本周更新笔记（最多 10 条）\n");
    var digests=notes.weeklyDigests(user,monday.atStartOfDay(zone).toInstant(),now);
    for(var note:digests)body.append("\n- ").append(note.title()).append("：").append(Objects.toString(note.summary(),"")).append('\n');
    if(digests.isEmpty())body.append("暂无符合条件的笔记");
    String text=body.toString();
    var note=notes.create(user,Map.of("title",title,"content",text,"sourceType","SCHEDULED_TASK","sourceId",claim));
    String saved="周报已保存至笔记 #"+note.get("id");
    if(grant.account()==null)return saved;
    String status;
    try{
      if(!grant.equals(active(user,id))||!today.equals(LocalDate.now(clock.withZone(zone))))throw ApiException.invalid("授权已变化");
      status=mail.send(user,new MailDtos.SendInput(grant.account().toString(),List.of(grant.recipient()),List.of(),title,text,List.of())).sendStatus();
    }catch(RuntimeException e){status="unknown";}
    if(!"sent".equals(status))throw ApiException.invalid(saved+("pending".equals(status)?"，SMTP 已接受但本地记录失败":"，邮件未确认送出")+"，请核实发件箱，未自动重试");
    return saved+"，SMTP 已接受邮件";
  }
}
