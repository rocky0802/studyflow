package com.studyflow.workspace.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.studyflow.common.ApiException;
import com.studyflow.logging.Events;
import com.studyflow.learning.StudyRoutines;
import com.studyflow.notification.event.Notice;
import com.studyflow.notification.event.NoticeKind;
import org.springframework.context.ApplicationEventPublisher;
import com.studyflow.workspace.dto.WorkspaceRequests;
import com.studyflow.workspace.dto.WorkspaceRequests.Status;
import com.studyflow.workspace.entity.LearningTodo;
import com.studyflow.workspace.mapper.LearningTodoMapper;
import com.studyflow.workspace.vo.WorkspaceViews.Todo;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LearningTodos {
  private final LearningTodoMapper mapper;
  private final JdbcTemplate db;

  private final ApplicationEventPublisher events;
  public LearningTodos(LearningTodoMapper mapper,JdbcTemplate db,ApplicationEventPublisher events) {
    this.mapper=mapper; this.db=db; this.events=events;
  }

  public List<Todo> list(long user,long start,long end,long now,boolean overdue,int limit,int offset) {
    var query=Wrappers.<LearningTodo>query().eq("user_id",user).eq("deleted",false);
    if(overdue) query.in("status","OPEN","IN_PROGRESS").lt("due_at",now).orderByAsc("due_at");
    else query.ge("scheduled_at",start).lt("scheduled_at",end).orderByAsc("scheduled_at");
    return mapper.selectList(query.orderByAsc("id").last("LIMIT "+limit+" OFFSET "+offset))
        .stream().map(LearningTodos::view).toList();
  }

  @Transactional
  public Todo create(long user,WorkspaceRequests.Todo request) {
    var t=new LearningTodo();
    t.id=UUID.randomUUID().toString(); t.userId=user; t.deleted=false;
    t.createdAt=t.updatedAt=System.currentTimeMillis(); t.status=Status.OPEN.name();
    apply(t,request); mapper.insert(t);
    syncReminder(t);
    events.publishEvent(Notice.qq(user,NoticeKind.PLAN_CREATED,t.id,t.id));
    return view(t);
  }

  @Transactional
  public Todo update(long user,String id,WorkspaceRequests.Todo request) {
    var t=owned(user,id); Long previousDue=t.dueAt;apply(t,request); t.updatedAt=System.currentTimeMillis();
    mapper.update(null,Wrappers.<LearningTodo>update().eq("id",id).eq("user_id",user).eq("deleted",false)
        .set("title",t.title).set("description",t.description).set("priority",t.priority)
        .set("scheduled_at",t.scheduledAt).set("due_at",t.dueAt).set("source_type",t.sourceType)
        .set("source_id",t.sourceId).set("updated_at",t.updatedAt));
    if(!Objects.equals(previousDue,t.dueAt)) syncReminder(t);
    return view(t);
  }

  @Transactional
  public Todo snapshot(long user,String id) { return view(owned(user,id)); }

  @Transactional
  public Todo complete(long user,Todo expected) {
    // Hold the row lock from comparison through the status change, not during confirmation.
    if(!isPending(expected.status()) || !expected.equals(snapshot(user,expected.id())))
      throw ApiException.invalid("待办已变更，请重新确认");
    return status(user,expected.id(),Status.COMPLETED);
  }

  @Transactional
  public Todo status(long user,String id,Status status) {
    var t=owned(user,id);
    if(t.status.equals(status.name())) return view(t);
    if(Status.CANCELLED.name().equals(t.status) && status!=Status.OPEN)
      throw ApiException.invalid("请先恢复已取消的待办");
    boolean wasPending=isPending(t.status);
    t.status=status.name(); t.updatedAt=System.currentTimeMillis();
    t.completedAt=status==Status.COMPLETED?t.updatedAt:null;
    if(status==Status.IN_PROGRESS)
      db.update("UPDATE learning_todo SET started_at=COALESCE(started_at,?) WHERE user_id=? AND id=?",t.updatedAt,user,id);
    mapper.update(null,Wrappers.<LearningTodo>update().eq("id",id).eq("user_id",user).eq("deleted",false)
        .set("status",t.status).set("completed_at",t.completedAt).set("updated_at",t.updatedAt));
    if(wasPending!=isPending(t.status)) syncReminder(t);
    Events.info("workspace","todo_status_changed","userId",user,"taskId",id,"status",status);
    return view(t);
  }

  public static boolean isPending(String status) {
    return Status.OPEN.name().equals(status) || Status.IN_PROGRESS.name().equals(status);
  }

  @Transactional
  public void delete(long user,String id) {
    owned(user,id);
    mapper.update(null,Wrappers.<LearningTodo>update().eq("id",id).eq("user_id",user)
        .set("deleted",true).set("next_notice",null).set("updated_at",System.currentTimeMillis()));
  }

  private void syncReminder(LearningTodo t) {
    Long explicit=db.queryForObject("SELECT remind_at FROM learning_todo WHERE user_id=? AND id=?",Long.class,t.userId,t.id);
    if(explicit!=null&&t.dueAt!=null&&explicit>t.dueAt) explicit=null;
    db.update("UPDATE learning_todo SET remind_at=?,next_notice=? WHERE user_id=? AND id=?",explicit,
        isPending(t.status)?StudyRoutines.nextNotice(explicit,t.dueAt,System.currentTimeMillis()):null,t.userId,t.id);
  }

  private LearningTodo owned(long user,String id) {
    var row=mapper.selectOne(Wrappers.<LearningTodo>query().eq("id",id).eq("user_id",user).eq("deleted",false).last("FOR UPDATE"));
    if(row==null) throw ApiException.missing();
    return row;
  }

  private void apply(LearningTodo t,WorkspaceRequests.Todo input) {
    if ((input.sourceType()==null)!=(input.sourceId()==null)) throw ApiException.invalid("请同时指定关联资源类型和 ID");
    if(input.sourceType()!=null) {
      String table=switch(input.sourceType()) {
        case CHAT -> "chat_conversations";
        case DOCUMENT -> "knowledge_document";
        case NOTE -> "studyflow_notes";
        case SCHEDULED_TASK -> "studyflow_scheduled_tasks";
      };
      Object source=input.sourceId();
      if(input.sourceType()==WorkspaceRequests.Source.NOTE) {
        try { source=Long.parseLong(input.sourceId()); }
        catch(NumberFormatException ex) { throw ApiException.missing(); }
      }
      String live=input.sourceType()==WorkspaceRequests.Source.NOTE?" AND deleted_at IS NULL":"";
      if(db.queryForObject("SELECT COUNT(*) FROM "+table+" WHERE id=? AND user_id=?"+live,Long.class,source,t.userId)==0) throw ApiException.missing();
    }
    t.title=input.title().strip(); t.description=input.description()==null?"":input.description().strip();
    t.priority=input.priority().name(); t.sourceType=input.sourceType()==null?null:input.sourceType().name(); t.sourceId=input.sourceId();
    if(input.scheduledAt()!=null) t.scheduledAt=epoch(input.scheduledAt());
    else if(t.scheduledAt==null) t.scheduledAt=t.createdAt;
    t.dueAt=input.dueAt()==null?null:epoch(input.dueAt());
    if(t.dueAt!=null && t.dueAt<t.scheduledAt) throw ApiException.invalid("截止时间不能早于计划时间");
  }

  private long epoch(Instant value) {
    if(value.isBefore(Instant.parse("1900-01-01T00:00:00Z")) || !value.isBefore(Instant.parse("2100-01-01T00:00:00Z"))) {
      throw ApiException.invalid("计划时间超出支持范围");
    }
    return value.toEpochMilli();
  }

  private static Todo view(LearningTodo t) {
    return new Todo(t.id,t.title,t.description,t.priority,t.status,Instant.ofEpochMilli(t.scheduledAt),
        t.dueAt==null?null:Instant.ofEpochMilli(t.dueAt),t.completedAt==null?null:Instant.ofEpochMilli(t.completedAt),t.sourceType,t.sourceId);
  }
}
