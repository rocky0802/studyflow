package com.studyflow.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.workspace.dto.WorkspaceRequests;
import com.studyflow.workspace.dto.WorkspaceRequests.*;
import com.studyflow.workspace.mapper.WorkspaceReadRepository;
import com.studyflow.workspace.service.LearningTodos;
import com.studyflow.workspace.service.WorkspaceService;
import com.studyflow.workspace.vo.WorkspaceViews.Todo;
import java.sql.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.studyflow.learning.PlanDtos.*;

@Service
@Transactional(readOnly=true)
public class StudyTasks {
  private final JdbcTemplate db;
  private final LearningTodos legacy;
  private final WorkspaceService workspace;
  private final WorkspaceReadRepository reads;
  private final ObjectMapper json;

  StudyTasks(JdbcTemplate db,LearningTodos legacy,WorkspaceService workspace,WorkspaceReadRepository reads,ObjectMapper json) {
    this.db=db;this.legacy=legacy;this.workspace=workspace;this.reads=reads;this.json=json;
  }

  public LocalDate today(long user) { return LocalDate.now(workspace.zone(user)); }

  public Map<LocalDate,Long> calendar(long user,LocalDate from) {
    var zone=workspace.zone(user);
    var counts=new LinkedHashMap<LocalDate,Long>();
    for(int i=0;i<7;i++) {
      var day=from.plusDays(i);
      counts.put(day,reads.tasks(user,ms(day,zone),ms(day.plusDays(1),zone)).planned());
    }
    return counts;
  }

  public Statistics statistics(long user) {
    var p=reads.profile(user);
    var now=ZonedDateTime.now(workspace.zone(user));
    var date=now.toLocalDate();
    long start=ms(date,now.getZone());
    var counts=reads.tasks(user,start,ms(date.plusDays(1),now.getZone()));
    return new Statistics(date,now.getZone().getId(),counts.planned(),counts.scheduledCompleted(),
        counts.planned()-counts.scheduledCompleted()-counts.inProgress(),counts.inProgress(),counts.rate(),
        reads.completedTasks(user),reads.studySeconds(user,start,now.toInstant().toEpochMilli())/60,p.targetMinutes());
  }

  public Page<Task> list(long user,LocalDate from,LocalDate to,String keyword,Status status,Priority priority,
      Origin origin,String planId,Sort sort,int limit,int offset) {
    if(limit<1||limit>100||offset<0||offset>1_000_000) throw ApiException.invalid("分页范围错误");
    if(from!=null && to!=null && to.isBefore(from)) throw ApiException.invalid("结束日期不能早于开始日期");
    var zone=workspace.zone(user);
    var args=new ArrayList<Object>();args.add(user);
    var where=new StringBuilder(" FROM learning_todo WHERE user_id=? AND deleted=FALSE");
    if(from!=null) condition(where,args,"scheduled_at>=?",ms(from,zone));
    if(to!=null) condition(where,args,"scheduled_at<?",ms(to.plusDays(1),zone));
    if(status!=null) condition(where,args,"status=?",status.name());
    if(priority!=null) condition(where,args,"priority=?",priority.name());
    if(origin!=null) condition(where,args,"origin=?",origin.name());
    if(planId!=null) condition(where,args,"plan_id=?",planId);
    if(keyword!=null && !keyword.isBlank()) {
      String q=keyword.strip();if(q.length()>200) throw ApiException.invalid("搜索内容过长");
      condition(where,args,"LOCATE(LOWER(?), LOWER(CONCAT(title,' ',description,' ',course_name)))>0",q);
    }
    long total=db.queryForObject("SELECT COUNT(*)"+where,Long.class,args.toArray());
    String order=switch(sort) {
      case DATE -> "scheduled_at";
      case DEADLINE -> "CASE WHEN due_at IS NULL THEN 1 ELSE 0 END,due_at";
      case PRIORITY -> "CASE priority WHEN 'HIGH' THEN 0 WHEN 'NORMAL' THEN 1 ELSE 2 END,scheduled_at";
      case RECENT -> "created_at DESC";
    };
    args.add(limit);args.add(offset);
    var rows=db.query("SELECT *"+where+" ORDER BY "+order+",id LIMIT ? OFFSET ?",(r,n)->row(r,zone),args.toArray());
    return new Page<>(rows.stream().map(t->enrich(user,t)).toList(),total);
  }

  public Task get(long user,String id) { return enrich(user,find(user,id,false)); }

  @Transactional
  public Task create(long user,TaskInput input,Origin origin,String planId) {
    var validated=validate(user,input,null);
    String id=legacy.create(user,validated).id();
    db.update("UPDATE learning_todo SET origin=?,plan_id=? WHERE user_id=? AND id=?",origin.name(),planId,user,id);
    details(user,id,input,true);
    return get(user,id);
  }

  @Transactional
  public List<Task> batch(long user,List<TaskInput> tasks) {
    return tasks.stream().map(t->create(user,t,Origin.MANUAL,null)).toList();
  }

  @Transactional
  public Task update(long user,String id,TaskInput input) {
    var old=find(user,id,true);
    if(old.planId()!=null && !old.date().equals(input.date()) && db.queryForObject("SELECT COUNT(*) FROM learning_plan WHERE user_id=? AND id=? AND start_date<=? AND end_date>=?",Long.class,user,old.planId(),input.date(),input.date())==0)
      throw ApiException.invalid("任务日期必须在关联的学习计划周期内");
    legacy.update(user,id,validate(user,input,old));
    details(user,id,input,!Objects.equals(old.remindAt(),input.remindAt())||!Objects.equals(old.todo().dueAt(),input.deadline()));
    return get(user,id);
  }

  @Transactional
  public Task transition(long user,String id,String action) {
    var row=find(user,id,true);
    var before=Status.valueOf(row.todo().status());
    Status next=switch(action) {
      case "start" -> {
        if(!LearningTodos.isPending(before.name())) throw ApiException.invalid("仅待完成任务可以开始学习");
        yield Status.IN_PROGRESS;
      }
      case "complete" -> Status.COMPLETED;
      case "reopen" -> before==Status.COMPLETED||before==Status.CANCELLED ? Status.OPEN : before;
      case "cancel" -> {
        if(before==Status.COMPLETED) throw ApiException.invalid("请先取消完成");
        yield Status.CANCELLED;
      }
      case "pause" -> before==Status.IN_PROGRESS ? Status.OPEN : before;
      default -> throw ApiException.missing();
    };
    legacy.status(user,id,next);
    return get(user,id);
  }

  @Transactional public void delete(long user,String id) { legacy.delete(user,id); }

  @Transactional public Task feedback(long user,String id,Feedback feedback) {
    if(!find(user,id,true).todo().status().equals("COMPLETED")) throw ApiException.invalid("请先完成学习任务");
    db.update("UPDATE learning_todo SET feedback=?,actual_minutes=?,updated_at=? WHERE user_id=? AND id=?",
        encode(feedback),feedback.actualMinutes(),System.currentTimeMillis(),user,id);
    return get(user,id);
  }

  public List<ResourceOption> options(long user,Kind kind,String base,String keyword) {
    String q=keyword==null?"":keyword.strip();
    if(q.length()>200) throw ApiException.invalid("搜索内容过长");
    return switch(kind) {
      case BASE -> db.query("SELECT id,name FROM knowledge_base WHERE user_id=? AND LOCATE(LOWER(?),LOWER(name))>0 ORDER BY updated_at DESC LIMIT 50",
          (r,n)->new ResourceOption(kind,r.getString(1),r.getString(2),null),user,q);
      case DOCUMENT -> db.query("SELECT id,name,knowledge_base_id FROM knowledge_document WHERE user_id=? AND LOCATE(LOWER(?),LOWER(name))>0"+
          (base==null?"":" AND knowledge_base_id=?")+" ORDER BY updated_at DESC LIMIT 50",
          (r,n)->new ResourceOption(kind,r.getString(1),r.getString(2),r.getString(3)),base==null?new Object[]{user,q}:new Object[]{user,q,base});
      case NOTE -> db.query("SELECT id,title FROM studyflow_notes WHERE user_id=? AND deleted_at IS NULL AND LOCATE(LOWER(?),LOWER(title))>0 ORDER BY updated_at DESC LIMIT 50",
          (r,n)->new ResourceOption(kind,r.getString(1),r.getString(2),null),user,q);
    };
  }

  public List<ResourceOption> resources(long user,List<Resource> values) {
    if(values==null) return List.of();
    if(values.size()>15 || new HashSet<>(values).size()!=values.size()) throw ApiException.invalid("学习资料重复或过多");
    return values.stream().map(r->resource(user,r).orElseThrow(ApiException::missing)).toList();
  }

  void validateInput(long user,TaskInput input) { validate(user,input,null); }

  private WorkspaceRequests.Todo validate(long user,TaskInput input,Task old) {
    resources(user,input.resources());
    var scheduled=Instant.ofEpochMilli(ms(input.date(),workspace.zone(user)));
    if(old!=null && old.date().equals(input.date()) && (input.deadline()==null || !input.deadline().isBefore(old.todo().scheduledAt()))) scheduled=old.todo().scheduledAt();
    if(input.remindAt()!=null && (input.remindAt().isBefore(Instant.parse("1900-01-01T00:00:00Z")) ||
        input.remindAt().isAfter(Instant.parse("2101-01-01T00:00:00Z")) || input.deadline()!=null && input.remindAt().isAfter(input.deadline())))
      throw ApiException.invalid("提醒时间无效或晚于截止时间");
    if(input.deadline()!=null && (input.deadline().isBefore(scheduled)||!input.deadline().isBefore(Instant.parse("2100-01-01T00:00:00Z"))))
      throw ApiException.invalid("截止时间无效或早于计划日期");
    return new WorkspaceRequests.Todo(input.title(),input.description(),input.priority(),scheduled,input.deadline(),
        old==null||old.todo().sourceType()==null?null:Source.valueOf(old.todo().sourceType()),old==null?null:old.todo().sourceId());
  }

  private void details(long user,String id,TaskInput input,boolean reschedule) {
    db.update("UPDATE learning_todo SET course_name=?,objective=?,estimated_minutes=? WHERE user_id=? AND id=?",
        text(input.courseName()),text(input.objective()),input.estimatedMinutes(),user,id);
    if(reschedule) db.update("UPDATE learning_todo SET remind_at=?,next_notice=CASE WHEN status IN ('OPEN','IN_PROGRESS') THEN ? ELSE NULL END WHERE user_id=? AND id=?",
        millis(input.remindAt()),StudyRoutines.nextNotice(millis(input.remindAt()),millis(input.deadline()),System.currentTimeMillis()),user,id);
    db.update("DELETE FROM learning_todo_resource WHERE todo_id=?",id);
    if(input.resources()!=null) for(var r:input.resources()) db.update("INSERT INTO learning_todo_resource(todo_id,kind,resource_id) VALUES(?,?,?)",id,r.kind().name(),r.id());
  }

  private Optional<ResourceOption> resource(long user,Resource r) {
    String select=switch(r.kind()) {
      case BASE -> "SELECT name,NULL FROM knowledge_base WHERE user_id=? AND id=?";
      case DOCUMENT -> "SELECT name,knowledge_base_id FROM knowledge_document WHERE user_id=? AND id=?";
      case NOTE -> "SELECT title,NULL FROM studyflow_notes WHERE user_id=? AND id=? AND deleted_at IS NULL";
    };
    Object id=r.id();
    if(r.kind()==Kind.NOTE) try { id=Long.parseLong(r.id()); } catch(NumberFormatException e) { return Optional.empty(); }
    return db.query(select,(s,n)->new ResourceOption(r.kind(),r.id(),s.getString(1),s.getString(2)),user,id).stream().findFirst();
  }

  private Task find(long user,String id,boolean lock) {
    var zone=workspace.zone(user);
    return db.query("SELECT * FROM learning_todo WHERE user_id=? AND id=? AND deleted=FALSE"+(lock?" FOR UPDATE":""),
        (r,n)->row(r,zone),user,id).stream().findFirst().orElseThrow(ApiException::missing);
  }

  private Task row(ResultSet r,ZoneId zone) throws SQLException {
    var todo=new Todo(r.getString("id"),r.getString("title"),r.getString("description"),r.getString("priority"),r.getString("status"),
        instant(r,"scheduled_at"),instant(r,"due_at"),instant(r,"completed_at"),r.getString("source_type"),r.getString("source_id"));
    return new Task(todo,r.getString("plan_id"),Origin.valueOf(r.getString("origin")),r.getString("course_name"),r.getString("objective"),
        todo.scheduledAt().atZone(zone).toLocalDate(),r.getInt("estimated_minutes"),r.getObject("actual_minutes",Integer.class)==null?-1:r.getInt("actual_minutes"),
        instant(r,"started_at"),LearningTodos.isPending(todo.status())&&todo.dueAt()!=null&&todo.dueAt().isBefore(Instant.now()),
        instant(r,"remind_at"),decode(r.getString("feedback"),Feedback.class),List.of());
  }

  private Task enrich(long user,Task t) {
    var todo=t.todo();
    var refs=new LinkedHashSet<>(db.query("SELECT kind,resource_id FROM learning_todo_resource WHERE todo_id=?",
        (r,n)->new Resource(Kind.valueOf(r.getString(1)),r.getString(2)),todo.id()));
    if(Set.of("NOTE","DOCUMENT").contains(Objects.requireNonNullElse(todo.sourceType(),""))) refs.add(new Resource(Kind.valueOf(todo.sourceType()),todo.sourceId()));
    long actual=t.actualMinutes()>=0?t.actualMinutes():reads.taskStudyMinutes(user,todo.id());
    return new Task(todo,t.planId(),t.origin(),t.courseName(),t.objective(),t.date(),t.estimatedMinutes(),actual,t.startedAt(),
        t.overdue(),t.remindAt(),t.feedback(),refs.stream().flatMap(r->resource(user,r).stream()).toList());
  }

  String encode(Object value) {
    try {return json.writeValueAsString(value);} catch(JsonProcessingException e) {throw new IllegalStateException(e);}
  }
  <T> T decode(String value,Class<T> type) {
    try {return value==null?null:json.readValue(value,type);} catch(JsonProcessingException e) {throw new IllegalStateException(e);}
  }
  static long ms(LocalDate date,ZoneId zone) {
    if(date.getYear()<1900||date.getYear()>2100) throw ApiException.invalid("日期超出范围");
    return date.atStartOfDay(zone).toInstant().toEpochMilli();
  }
  static String text(String s) {return s==null?"":s.strip();}
  static Long millis(Instant at) {return at==null?null:at.toEpochMilli();}
  static Instant instant(ResultSet r,String name) throws SQLException {
    Long at=r.getObject(name,Long.class);return at==null?null:Instant.ofEpochMilli(at);
  }
  private static void condition(StringBuilder sql,List<Object> args,String clause,Object arg) {sql.append(" AND ").append(clause);args.add(arg);}
}
