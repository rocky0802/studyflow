package com.studyflow.learning;

import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.notification.event.*;
import com.studyflow.notification.listener.NotificationListener;
import com.studyflow.user.UserRepository;
import com.studyflow.workspace.service.WorkspaceService;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import static com.studyflow.learning.PlanDtos.*;

@Service
public class StudyRoutines {
  private static final Routine DEFAULT=new Routine(Frequency.OFF,LocalTime.of(8,0),false,null);
  private static final long LEAD=30*60_000;
  private record Due(long user,long at,String id) {}
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final StudyTasks tasks;
  private final StudyPlans plans;
  private final WorkspaceService workspace;
  private final UserRepository users;
  private final NotificationListener notices;
  private final Executor ai;
  private final Semaphore automatic=new Semaphore(1);

  StudyRoutines(JdbcTemplate db,TransactionTemplate tx,StudyTasks tasks,StudyPlans plans,WorkspaceService workspace,
      UserRepository users,NotificationListener notices,@Qualifier("aiExecutor") Executor ai) {
    this.db=db;this.tx=tx;this.tasks=tasks;this.plans=plans;this.workspace=workspace;this.users=users;this.notices=notices;this.ai=ai;
  }

  public Routine get(long user) {
    return db.queryForList("SELECT config FROM learning_routine WHERE user_id=?",String.class,user).stream()
        .findFirst().map(s->tasks.decode(s,Routine.class)).orElse(DEFAULT);
  }

  public Routine save(long user,Routine input) {
    if(input.frequency()!=Frequency.OFF) {
      if(input.input()==null||input.input().adjustPlanId()!=null||input.input().deadline()!=null) throw ApiException.invalid("自动规划需要独立的学习目标，不能设置固定截止日期或调整现有计划");
      tasks.resources(user,input.input().resources());
    }
    return tx.execute(s->{
      users.lock(user);
      String data=tasks.encode(input);
      var now=ZonedDateTime.now(workspace.zone(user));
      Long plan=input.frequency()==Frequency.OFF?null:next(now,input.time(),input.frequency());
      Long digest=input.dailyDigest()?next(now,input.time(),Frequency.DAILY):null;
      if(db.update("UPDATE learning_routine SET config=?,next_plan=?,next_digest=? WHERE user_id=?",data,plan,digest,user)==0 &&
          db.queryForObject("SELECT COUNT(*) FROM learning_routine WHERE user_id=?",Long.class,user)==0)
        db.update("INSERT INTO learning_routine(user_id,config,next_plan,next_digest) VALUES(?,?,?,?)",user,data,plan,digest);
      return input;
    });
  }

  public void dispatchDue() {
    long now=System.currentTimeMillis();
    db.query("SELECT user_id,next_notice,id FROM learning_todo WHERE next_notice<=? AND deleted=FALSE AND status IN ('OPEN','IN_PROGRESS') ORDER BY next_notice LIMIT 40",
        (r,n)->new Due(r.getLong(1),r.getLong(2),r.getString(3)),now).forEach(d->safely(()->remind(d)));
    due("next_digest",now,20).forEach(d->safely(()->routine(d,false)));
    var ready=due("next_plan",now,1);
    if(!ready.isEmpty()&&automatic.tryAcquire()) try {
      ai.execute(()->{try {safely(()->routine(ready.get(0),true));} finally {automatic.release();}});
    } catch(RejectedExecutionException e) {automatic.release();Events.warn("learning","auto_plan_busy",e);}
  }

  private List<Due> due(String column,long now,int limit) {
    return db.query("SELECT user_id,"+column+" FROM learning_routine WHERE "+column+"<=? ORDER BY "+column+" LIMIT ?",
        (r,n)->new Due(r.getLong(1),r.getLong(2),null),now,limit);
  }

  private void remind(Due d) {
    tx.executeWithoutResult(s->{
      db.query("SELECT title,remind_at,due_at FROM learning_todo WHERE user_id=? AND id=? AND next_notice=? AND deleted=FALSE AND status IN ('OPEN','IN_PROGRESS') FOR UPDATE",
          (r,n)->new Object[]{r.getString(1),r.getObject(2,Long.class),r.getObject(3,Long.class)},d.user,d.id,d.at).stream().findFirst().ifPresent(row->{
            var explicit=(Long)row[1];var deadline=(Long)row[2];long now=System.currentTimeMillis();
            var kind=Objects.equals(deadline,d.at)?NoticeKind.STUDY_OVERDUE:Objects.equals(explicit,d.at)?NoticeKind.STUDY_REMINDER:NoticeKind.STUDY_DEADLINE;
            if(kind!=NoticeKind.STUDY_DEADLINE||deadline>now) notify(d,kind,(String)row[0]);
            db.update("UPDATE learning_todo SET next_notice=? WHERE user_id=? AND id=?",nextNotice(explicit,deadline,d.at),d.user,d.id);
          });
    });
  }

  public static Long nextNotice(Long explicit,Long deadline,long after) {
    return java.util.stream.Stream.of(explicit,deadline,deadline==null?null:deadline-LEAD)
        .filter(Objects::nonNull).filter(t->t>after).min(Long::compare).orElse(null);
  }

  private void routine(Due d,boolean auto) {
    String column=auto?"next_plan":"next_digest";
    var config=tx.execute(s->{
      users.lock(d.user);
      var input=get(d.user);
      if(auto?input.frequency()==Frequency.OFF:!input.dailyDigest()) return null;
      var now=ZonedDateTime.now(workspace.zone(d.user));
      long next=next(now,input.time(),auto?input.frequency():Frequency.DAILY);
      if(db.update("UPDATE learning_routine SET "+column+"=? WHERE user_id=? AND "+column+"=?",next,d.user,d.at)!=1) return null;
      if(!auto) {
        var stats=tasks.statistics(d.user);
        if(stats.todayPending()+stats.todayInProgress()>0) notify(d,NoticeKind.STUDY_DIGEST,"今日还有 "+(stats.todayPending()+stats.todayInProgress())+" 项学习任务待完成");
      }
      return input;
    });
    if(auto&&config!=null) {
      String id=UUID.nameUUIDFromBytes(("auto:"+d.user+":"+d.at).getBytes(StandardCharsets.UTF_8)).toString();
      try {
        plans.generate(d.user,id,config.input(),Origin.AUTO);
        notify(new Due(d.user,d.at,id),NoticeKind.STUDY_DRAFT,"请预览并确认，尚未创建正式任务");
      } catch(RuntimeException ex) {
        notify(d,NoticeKind.STUDY_AUTO_FAILED,"请检查模型及资料配置，或手动重试");
        throw ex;
      }
    }
  }

  static long next(ZonedDateTime now,LocalTime time,Frequency frequency) {
    var day=now.toLocalDate();
    if(frequency==Frequency.WEEKLY) day=day.with(java.time.temporal.TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    var candidate=day.atTime(time).atZone(now.getZone());
    if(!candidate.isAfter(now)) candidate=(frequency==Frequency.WEEKLY?day.plusWeeks(1):day.plusDays(1)).atTime(time).atZone(now.getZone());
    return candidate.toInstant().toEpochMilli();
  }

  private void notify(Due d,NoticeKind kind,String label) {
    notices.createReminder(new Notice(d.user,kind,d.id,Objects.toString(d.id,"routine")+":"+d.at,Instant.now(),label,Set.of("in_app")));
  }

  private void safely(Runnable action) {
    try {action.run();} catch(RuntimeException e) {Events.warn("learning","routine_dispatch_failed",e);}
  }
}
