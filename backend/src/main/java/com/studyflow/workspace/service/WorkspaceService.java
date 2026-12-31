package com.studyflow.workspace.service;

import com.studyflow.common.ApiException;
import com.studyflow.common.BusinessTime;
import com.studyflow.workspace.mapper.WorkspaceReadRepository;
import com.studyflow.workspace.vo.WorkspaceViews.*;
import java.time.*;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class WorkspaceService {
  private final WorkspaceReadRepository reads;
  private final LearningTodos todos;

  public WorkspaceService(WorkspaceReadRepository reads,LearningTodos todos) {
    this.reads=reads;
    this.todos=todos;
  }

  public Overview overview(long user) {
    var profile=reads.profile(user);
    ZonedDateTime now=ZonedDateTime.now(zone(profile));
    LocalDate today=now.toLocalDate();
    long start=midnight(today,now.getZone()), end=midnight(today.plusDays(1),now.getZone());
    var calendar=calendar(user,now,14,true);
    var stats=statistics(user,now,calendar);
    var tasks=reads.tasks(user,start,end);
    var progress=new Progress(tasks.planned(),tasks.scheduledCompleted(),tasks.planned()-tasks.scheduledCompleted(),
        tasks.rate(),profile.targetMinutes(),stats.todaySeconds());
    var welcome=new Welcome(profile.nickname(),profile.avatar(),today,
        today.getDayOfWeek().getDisplayName(TextStyle.FULL,Locale.CHINA),now.getZone().getId(),greeting(now.getHour()));
    long timestamp=now.toInstant().toEpochMilli();
    return new Overview(welcome,progress,stats,todos.list(user,start,end,timestamp,false,20,0),
        calendar.trend(today,7),reads.activities(user,0,timestamp+1,5,0));
  }

  private String greeting(int hour) {
    if(hour<5) return "凌晨好";
    if(hour<9) return "早上好";
    if(hour<12) return "上午好";
    if(hour<14) return "中午好";
    return hour<18?"下午好":"晚上好";
  }

  private static ZoneId zone(WorkspaceReadRepository.Profile p) {
    try { return p.zone()==null ? BusinessTime.ZONE : ZoneId.of(p.zone()); }
    catch(DateTimeException invalid) { return BusinessTime.ZONE; }
  }

  public ZoneId zone(long user) { return zone(reads.profile(user)); }

  public ZonedDateTime dayStart(long user,LocalDate date) {
    var zone=zone(user);
    if(date==null) date=LocalDate.now(zone);
    if(date.getYear()<1900 || date.getYear()>2100) throw ApiException.invalid("日期超出范围");
    return date.atStartOfDay(zone);
  }

  public List<Todo> list(long user,LocalDate date,boolean overdue,int limit,int offset) {
    checkPage(limit,offset);
    var start=dayStart(user,date);
    return todos.list(user,start.toInstant().toEpochMilli(),midnight(start.toLocalDate().plusDays(1),start.getZone()),System.currentTimeMillis(),overdue,limit,offset);
  }

  public List<Activity> activities(long user,int limit,int offset) {
    checkPage(limit,offset);
    return reads.activities(user,0,System.currentTimeMillis()+1,limit,offset);
  }

  private void checkPage(int limit,int offset) {
    if(limit<1 || limit>100 || offset<0 || offset>1_000_000) throw ApiException.invalid("分页范围错误");
  }

  public Trend trends(long user,int days) {
    if(days!=7 && days!=30) throw ApiException.invalid("仅支持 7 天或 30 天");
    var now=ZonedDateTime.now(zone(user));
    return calendar(user,now,days,false).trend(now.toLocalDate(),days);
  }

  public Statistics statistics(long user) {
    return statistics(user,ZonedDateTime.now(zone(user)));
  }

  public Statistics statistics(long user,ZonedDateTime now) {
    return statistics(user,now,calendar(user,now,14,true));
  }

  public StudyTime studyTime(long user, Instant now) {
    var zone=zone(user);
    var today=now.atZone(zone).toLocalDate();
    var week=today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    long end=now.toEpochMilli();
    return new StudyTime(
        reads.studySeconds(user,midnight(today,zone),end),
        reads.studySeconds(user,midnight(week,zone),end),
        reads.studySeconds(user,midnight(today.withDayOfMonth(1),zone),end),
        reads.studySeconds(user,0,end));
  }

  public record StudyTime(long todaySeconds,long weekSeconds,long monthSeconds,long totalSeconds) {}

  private Statistics statistics(long user,ZonedDateTime now,LearningCalendar calendar) {
    var today=now.toLocalDate();
    var monday=today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    var zone=now.getZone();
    var tasks=reads.tasks(user,midnight(monday,zone),midnight(monday.plusWeeks(1),zone));
    var time=studyTime(user,now.toInstant());
    long week=time.weekSeconds(), previous=calendar.previousMs/1000;
    Double change=previous==0?null:Math.round((week-previous)*1000.0/previous)/10.0;
    LocalDate last=null;
    int run=0,longest=0;
    for(var day:calendar.days.keySet()) {
      run=last!=null && last.plusDays(1).equals(day)?run+1:1;
      longest=Math.max(longest,run);
      last=day;
    }
    int streak=last==null || last.isBefore(today.minusDays(1))?0:run;
    return new Statistics(week,previous,change,time.todaySeconds(),time.monthSeconds(),time.totalSeconds(),reads.completedTasks(user),
        reads.documents(user),tasks.completed(),
        tasks.planned(),tasks.scheduledCompleted(),percent(tasks.scheduledCompleted(),tasks.planned()),streak,longest,last,today.equals(last));
  }

  private Integer percent(long count,long total) { return total==0?null:(int)Math.round(100.0*count/total); }
  private static long midnight(LocalDate date,ZoneId zone) { return date.atStartOfDay(zone).toInstant().toEpochMilli(); }

  private LearningCalendar calendar(long user,ZonedDateTime now,int days,boolean history) {
    var zone=now.getZone();
    var calendar=new LearningCalendar(now);
    long from=midnight(now.toLocalDate().minusDays(days-1),zone);
    long until=now.toInstant().toEpochMilli();
    if(history) reads.visitHistory(user,from,ms->calendar.day(Instant.ofEpochMilli(ms)));
    for(var interval:reads.intervals(user,from,until)) {
      calendar.interval(interval.start(),Math.min(interval.end(),until));
    }
    reads.visitEvents(user,history?0:from,until+1,(instant,task)->{
      var day=calendar.day(instant);
      day.activities++;
      if(task) day.completed++;
    });
    return calendar;
  }

  static final class LearningCalendar {
    private static final class Counts { long ms,completed,activities; }
    private final NavigableMap<LocalDate,Counts> days=new TreeMap<>();
    private final ZoneId zone;
    private final long monday,previousMonday,previousCutoff;
    long weekMs,previousMs;

    LearningCalendar(ZonedDateTime now) {
      zone=now.getZone();
      var start=now.toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      monday=midnight(start,zone);
      previousMonday=midnight(start.minusWeeks(1),zone);
      previousCutoff=now.minusWeeks(1).toInstant().toEpochMilli();
    }

    Counts day(Instant time) { return days.computeIfAbsent(time.atZone(zone).toLocalDate(),d->new Counts()); }
    long seconds(LocalDate date) { return days.containsKey(date)?days.get(date).ms/1000:0; }

    void interval(long start,long end) {
      weekMs+=Math.max(0,end-Math.max(start,monday));
      previousMs+=Math.max(0,Math.min(end,previousCutoff)-Math.max(start,previousMonday));
      while(start<end) {
        var at=Instant.ofEpochMilli(start);
        long next=Math.min(end,midnight(at.atZone(zone).toLocalDate().plusDays(1),zone));
        day(at).ms+=next-start;
        start=next;
      }
    }

    Trend trend(LocalDate today,int count) {
      var result=new ArrayList<Day>();
      long total=0;
      for(int i=count-1;i>=0;i--) {
        var date=today.minusDays(i);
        var day=days.getOrDefault(date,new Counts());
        total+=day.ms;
        result.add(new Day(date,day.ms/1000,day.completed,day.activities));
      }
      return new Trend(result,total/1000);
    }
  }
}
