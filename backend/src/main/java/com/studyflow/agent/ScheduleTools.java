package com.studyflow.agent;

import com.studyflow.common.ApiException;
import com.studyflow.learning.LearningPreferences;
import com.studyflow.tasks.ScheduledTaskService;
import com.studyflow.tasks.WeeklyReportService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
import static com.studyflow.agent.ToolRegistry.*;
import static com.studyflow.agent.ToolRegistry.Risk.*;

@Component
record ScheduleTools(ObjectProvider<ScheduledTaskService> provider,LearningPreferences preferences,WeeklyReportService reports) {
  private Result taskResult(Map<String,Object> row,String summary){
    var data=only(row,"id","name","type","enabled","scheduleStatus","scheduleType","weekdays","runTime","timezone",
        "nextRunAt","endAt","runCount","maxRuns","notificationChannels","lastRunStatus");
    return new Result(data,summary,row.get("id").toString(),only(data,"name","scheduleType","runTime","weekdays","nextRunAt",
        "timezone","notificationChannels","maxRuns","endAt"));
  }
  void register(ToolRegistry r){
    r.add("schedule","list_scheduled_tasks","查询后台任务",READ,"keyword?:100 page?:int",(t,a)->read(()->{
      var page=provider.getObject().list(t.userId,text(a,"keyword"),"","",a.path("page").asInt(1),10);
      return Map.of("total",page.get("total"),"items",((List<?>)page.get("items")).stream().map(row->only((Map<?,?>)row,"id","name","type","enabled","scheduleType","nextRunAt","timezone")).toList());
    },"已查询定时任务"));
    r.add("schedule","get_task_executions","最近十次执行状态",READ,"keyword?:100",(t,a)->read(()->provider.getObject().executions(t.userId,text(a,"keyword"),"").stream()
        .limit(10).map(e->only(e,"taskName","id","taskId","status","startedAt","finishedAt")).toList(),"已查询执行记录"));
    r.add("schedule","create_scheduled_task","创建站内提醒，不执行其他操作。once 必须指定 date (YYYY-MM-DD)，weekly 必须给 weekdays（周一至日为字符串1至7），time 为 HH:mm",CREATE,
        "name:100 content:2000 type:once|daily|weekly time:5 date?:10 weekdays?:array",(t,a)->{
      String type=text(a,"type");String zone=preferences.get(t.userId).timezone();
      if(type.equals("weekly")!=a.has("weekdays")||type.equals("once")&&!a.has("date"))throw ApiException.invalid("请明确提醒日期或星期");
      Map<String,Object> data=new LinkedHashMap<>(Map.of("name",text(a,"name"),"type","reminder","content",text(a,"content"),"scheduleType",type,
          "runTime",text(a,"time"),"timezone",zone,"notificationChannels",List.of("in_app"),"retryCount",0));
      if(a.has("date"))data.put("startAt",LocalDate.parse(text(a,"date")).toString());
      if(type.equals("once"))data.put("maxRuns",1);
      if(type.equals("weekly"))data.put("weekdays",strings(a.path("weekdays")).stream().map(Integer::valueOf).distinct().toList());
      var service=provider.getObject();var times=service.preview(t.userId,data);
      if(times.isEmpty())throw ApiException.invalid("没有可用的未来执行时间");
      var preview=new LinkedHashMap<>(data);preview.put("下次执行",com.studyflow.common.BusinessTime.display(Instant.parse(times.get(0)).atZone(ZoneId.of(zone))));
      return new Plan(preview,()->{
        if(!times.equals(service.preview(t.userId,data)))throw ApiException.invalid("执行时间已变化，请重新确认");
        var row=service.save(t.userId,null,data);
        return taskResult(row,"已创建站内提醒");
      });
    });
    r.add("schedule","get_scheduled_task","查询任务的调度规则和执行状态",READ,"id",(t,a)->new Plan(Map.of(),()->
        taskResult(provider.getObject().get(t.userId,text(a,"id")),"已查询任务详情")));
    r.add("schedule","schedule_weekly_report","每周日汇总本周学习统计和笔记并保存周报。必须询问明确的 HH:mm 及授权次数（1 至 12）。仅用户要求发给本人时提供已连接的 accountId，未指定则不发邮件。",
        CHANGE,"time:5 runs:int accountId?:20",(t,a)->{
      var grant=reports.prepare(t.userId,text(a,"time"),a.get("runs").intValue(),a.has("accountId")?Long.valueOf(text(a,"accountId")):null);
      var service=provider.getObject();var times=service.preview(t.userId,reports.schedule(grant));
      if(times.isEmpty())throw ApiException.invalid("没有可用的未来执行时间");
      var first=Instant.parse(times.get(0)).atZone(ZoneId.of(grant.zone()));
      var preview=new LinkedHashMap<String,Object>();
      preview.put("授权范围",grant.scope());preview.put("执行规则","每周日 "+grant.time());preview.put("timezone",grant.zone());
      preview.put("下次执行",first.toLocalDate()+" "+grant.time());preview.put("maxRuns",grant.runs());
      preview.put("endAt",first.toLocalDate().plusWeeks(grant.runs()-1).toString());
      if(grant.account()!=null)preview.put("发件及收件邮箱",grant.recipient()+" (#"+grant.account()+")");
      preview.put("限制","授权期内自动执行，不跨日补发，失败不自动重试。可在定时任务中暂停或删除以撤销授权。");
      return new Plan(preview,()->{
        var row=service.authorizeReport(t.userId,grant,first.toInstant());
        return taskResult(row,"已授权学习周报");
      });
    });
    r.add("schedule","update_scheduled_task","修改站内提醒名称、内容或执行时间 HH:mm，不改变发送渠道",CHANGE,"id name?:100 content?:2000 time?:5",(t,a)->{
      var service=provider.getObject();String id=text(a,"id");var task=service.get(t.userId,id);
      if(!"reminder".equals(task.get("type"))||!List.of("in_app").equals(task.get("notificationChannels")))throw ApiException.invalid("仅可修改站内提醒");
      var patch=new LinkedHashMap<String,Object>();
      for(String key:List.of("name","content"))if(a.has(key))patch.put(key,text(a,key));
      if(a.has("time")){
        if(!Set.of("once","daily","weekly","monthly").contains(task.get("scheduleType")))throw ApiException.invalid("此类提醒不支持修改时间");
        patch.put("runTime",text(a,"time"));
      }
      if(patch.isEmpty())throw ApiException.invalid("请提供要修改的内容");
      var preview=only(task,"id","name","timezone","scheduleType");preview.put("变更",patch);
      var config=new LinkedHashMap<>(patch);config.put("id",id);
      var times=service.preview(t.userId,config);
      if(!times.isEmpty())preview.put("下次执行",times.get(0));
      return new Plan(preview,()->{
        if(!times.equals(service.preview(t.userId,config)))throw ApiException.invalid("执行时间已变化，请重新确认");
        return taskResult(service.changeReminder(t.userId,id,task,patch),"已修改站内提醒");
      });
    });
    for(String op:List.of("pause","resume","delete")){
      boolean delete=op.equals("delete");String label=delete?"删除":op.equals("resume")?"恢复":"暂停";
      r.add("schedule",op+"_scheduled_task",label+"后台提醒或学习周报",delete?DELETE:CHANGE,"id",(t,a)->{
        var service=provider.getObject();String id=text(a,"id");var task=service.get(t.userId,id);
        if(!Set.of("reminder","weekly_report").contains(task.get("type")))throw ApiException.invalid("此类任务请在定时任务页面管理");
        var preview=only(task,"id","name","description","scheduleType","runTime","timezone","nextRunAt","notificationChannels","endAt","runCount","maxRuns");preview.put("操作",label);
        return new Plan(preview,()->{
          if(!task.equals(service.get(t.userId,id)))throw ApiException.invalid("任务已变更，请重新确认");
          if(delete)service.remove(t.userId,id);else service.setEnabled(t.userId,id,op.equals("resume"));
          return saved(id,"已"+label+"任务："+task.get("name"));
        });
      });
    }
  }
}
