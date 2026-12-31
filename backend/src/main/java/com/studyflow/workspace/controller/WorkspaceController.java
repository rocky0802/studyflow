package com.studyflow.workspace.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.tasks.ScheduledTaskService;
import com.studyflow.workspace.dto.WorkspaceRequests;
import com.studyflow.workspace.service.*;
import com.studyflow.workspace.vo.WorkspaceViews.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/workspace")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class WorkspaceController {
  private final CurrentUser current;
  private final WorkspaceService workspace;
  private final LearningTodos todos;
  private final LearningSessions sessions;
  private final DailySuggestionService suggestions;
  private final ScheduledTaskService scheduled;

  public WorkspaceController(CurrentUser current,WorkspaceService workspace,LearningTodos todos,
      LearningSessions sessions,DailySuggestionService suggestions,ScheduledTaskService scheduled) {
    this.current=current;
    this.workspace=workspace;
    this.todos=todos;
    this.sessions=sessions;
    this.suggestions=suggestions;
    this.scheduled=scheduled;
  }

  @GetMapping("/overview")
  public ApiResponse<Overview> overview(HttpServletRequest request) {
    return ApiResponse.ok(workspace.overview(current.require(request)));
  }

  @GetMapping("/statistics")
  public ApiResponse<Statistics> statistics(HttpServletRequest request) {
    return ApiResponse.ok(workspace.statistics(current.require(request)));
  }

  @GetMapping("/trends")
  public ApiResponse<Trend> trends(HttpServletRequest request,@RequestParam(defaultValue="7") int days) {
    return ApiResponse.ok(workspace.trends(current.require(request),days));
  }

  @GetMapping("/activities")
  public ApiResponse<List<Activity>> activities(HttpServletRequest request,@RequestParam(defaultValue="20") int limit,
      @RequestParam(defaultValue="0") int offset) {
    return ApiResponse.ok(workspace.activities(current.require(request),limit,offset));
  }

  @GetMapping("/daily-suggestion")
  public ApiResponse<Suggestion> suggestion(HttpServletRequest request) {
    return ApiResponse.ok(suggestions.get(current.require(request),false));
  }

  @PostMapping("/daily-suggestion/regenerate")
  public ApiResponse<Suggestion> regenerate(HttpServletRequest request) {
    return ApiResponse.ok(suggestions.get(current.require(request),true));
  }

  @PostMapping("/daily-suggestion/todos")
  public ApiResponse<Map<String,String>> suggestionTodo(HttpServletRequest request,
      @Valid @RequestBody WorkspaceRequests.SuggestionTodo body) {
    return ApiResponse.ok(Map.of("todoId",suggestions.addTodo(current.require(request),body)));
  }

  @GetMapping("/reminders")
  public ApiResponse<List<ScheduledTaskService.Reminder>> reminders(HttpServletRequest request,@RequestParam LocalDate date) {
    long user=current.require(request);
    var start=workspace.dayStart(user,date);
    return ApiResponse.ok(scheduled.reminders(user,start.toInstant(),date.plusDays(1).atStartOfDay(start.getZone()).toInstant()));
  }

  @GetMapping("/todos")
  public ApiResponse<List<Todo>> list(HttpServletRequest request,@RequestParam(required=false) LocalDate date,
      @RequestParam(defaultValue="false") boolean overdue,@RequestParam(defaultValue="20") int limit,
      @RequestParam(defaultValue="0") int offset) {
    return ApiResponse.ok(workspace.list(current.require(request),date,overdue,limit,offset));
  }

  @PostMapping("/todos")
  public ApiResponse<Todo> create(HttpServletRequest request,@Valid @RequestBody WorkspaceRequests.Todo body) {
    return ApiResponse.ok(todos.create(current.require(request),body));
  }

  @PutMapping("/todos/{id}")
  public ApiResponse<Todo> update(HttpServletRequest request,@PathVariable String id,@Valid @RequestBody WorkspaceRequests.Todo body) {
    return ApiResponse.ok(todos.update(current.require(request),id,body));
  }

  @PatchMapping("/todos/{id}/status")
  public ApiResponse<Todo> status(HttpServletRequest request,@PathVariable String id,@Valid @RequestBody WorkspaceRequests.TodoStatus body) {
    return ApiResponse.ok(todos.status(current.require(request),id,body.status()));
  }

  @DeleteMapping("/todos/{id}")
  public ApiResponse<Void> delete(HttpServletRequest request,@PathVariable String id) {
    todos.delete(current.require(request),id);
    return ApiResponse.ok(null);
  }

  @PostMapping("/sessions")
  public ApiResponse<Session> start(HttpServletRequest request) {
    return ApiResponse.ok(sessions.start(current.require(request)));
  }

  @PostMapping("/sessions/{id}/heartbeat")
  public ApiResponse<Session> heartbeat(HttpServletRequest request,@PathVariable String id,
      @Valid @RequestBody WorkspaceRequests.Heartbeat body) {
    return ApiResponse.ok(sessions.heartbeat(current.require(request),id,body));
  }

  @PostMapping("/sessions/{id}/finish")
  public ApiResponse<Session> finish(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(sessions.finish(current.require(request),id));
  }
}
