package com.studyflow.learning;

import com.studyflow.common.ApiException;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.workspace.dto.WorkspaceRequests.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import static com.studyflow.learning.PlanDtos.*;

@RestController
@RequestMapping("/api/learning")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class StudyLearningController {
  public record Batch(@NotEmpty @Size(max=42) List<@NotNull @Valid TaskInput> tasks) {}
  public record Generate(@NotNull UUID requestId,@NotNull @Valid GenerationInput input) {}

  private final CurrentUser current;
  private final StudyTasks tasks;
  private final StudyPlans plans;
  private final StudyRoutines routines;

  public StudyLearningController(CurrentUser current,StudyTasks tasks,StudyPlans plans,StudyRoutines routines) {
    this.current=current;this.tasks=tasks;this.plans=plans;this.routines=routines;
  }

  @GetMapping("/tasks")
  public ApiResponse<Page<Task>> list(HttpServletRequest r,@RequestParam(required=false) LocalDate from,
      @RequestParam(required=false) LocalDate to,@RequestParam(required=false) String keyword,
      @RequestParam(required=false) String status,@RequestParam(required=false) Priority priority,
      @RequestParam(required=false) Origin origin,@RequestParam(required=false) String planId,
      @RequestParam(defaultValue="DATE") Sort sort,@RequestParam(defaultValue="20") int limit,
      @RequestParam(defaultValue="0") int offset) {
    return list(current.require(r),from,to,keyword,status,priority,origin,planId,sort,limit,offset);
  }
  @GetMapping("/tasks/today")
  public ApiResponse<Page<Task>> today(HttpServletRequest r,@RequestParam(required=false) String keyword,
      @RequestParam(required=false) String status,@RequestParam(required=false) Priority priority,
      @RequestParam(required=false) Origin origin,@RequestParam(defaultValue="DATE") Sort sort,
      @RequestParam(defaultValue="20") int limit,@RequestParam(defaultValue="0") int offset) {
    long user=current.require(r);
    var date=tasks.today(user);
    return list(user,date,date,keyword,status,priority,origin,null,sort,limit,offset);
  }
  private ApiResponse<Page<Task>> list(long user,LocalDate from,LocalDate to,String keyword,String status,
      Priority priority,Origin origin,String planId,Sort sort,int limit,int offset) {
    Status filter=null;
    if(status!=null) try {filter=Status.valueOf(status.equals("PENDING")?"OPEN":status);}
    catch(IllegalArgumentException e) {throw ApiException.invalid("任务状态无效");}
    return ApiResponse.ok(tasks.list(user,from,to,keyword,filter,priority,origin,planId,sort,limit,offset));
  }
  @GetMapping("/tasks/calendar") public ApiResponse<Map<LocalDate,Long>> calendar(HttpServletRequest r,@RequestParam LocalDate from) {
    return ApiResponse.ok(tasks.calendar(current.require(r),from));
  }
  @GetMapping("/tasks/statistics") public ApiResponse<Statistics> statistics(HttpServletRequest r) {
    return ApiResponse.ok(tasks.statistics(current.require(r)));
  }
  @GetMapping("/tasks/{id}") public ApiResponse<Task> task(HttpServletRequest r,@PathVariable String id) {
    return ApiResponse.ok(tasks.get(current.require(r),id));
  }
  @PostMapping("/tasks") public ApiResponse<Task> create(HttpServletRequest r,@Valid @RequestBody TaskInput input) {
    return ApiResponse.ok(tasks.create(current.require(r),input,Origin.MANUAL,null));
  }
  @PostMapping("/tasks/batch") public ApiResponse<List<Task>> batch(HttpServletRequest r,@Valid @RequestBody Batch input) {
    return ApiResponse.ok(tasks.batch(current.require(r),input.tasks()));
  }
  @PutMapping("/tasks/{id}") public ApiResponse<Task> update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody TaskInput input) {
    return ApiResponse.ok(tasks.update(current.require(r),id,input));
  }
  @DeleteMapping("/tasks/{id}") public ApiResponse<Void> delete(HttpServletRequest r,@PathVariable String id) {
    tasks.delete(current.require(r),id);return ApiResponse.ok(null);
  }
  @PostMapping("/tasks/{id}/{action:start|pause|complete|reopen|cancel}")
  public ApiResponse<Task> transition(HttpServletRequest r,@PathVariable String id,@PathVariable String action) {
    return ApiResponse.ok(tasks.transition(current.require(r),id,action));
  }
  @PutMapping("/tasks/{id}/feedback") public ApiResponse<Task> feedback(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Feedback input) {
    return ApiResponse.ok(tasks.feedback(current.require(r),id,input));
  }
  @GetMapping("/resources") public ApiResponse<List<ResourceOption>> resources(HttpServletRequest r,@RequestParam Kind kind,
      @RequestParam(required=false) String baseId,@RequestParam(required=false) String keyword) {
    return ApiResponse.ok(tasks.options(current.require(r),kind,baseId,keyword));
  }

  @GetMapping("/plans") public ApiResponse<Page<Plan>> plans(HttpServletRequest r,@RequestParam(defaultValue="20") int limit,
      @RequestParam(defaultValue="0") int offset) {
    return ApiResponse.ok(plans.list(current.require(r),limit,offset));
  }
  @GetMapping("/plans/{id}") public ApiResponse<Plan> plan(HttpServletRequest r,@PathVariable String id) {
    return ApiResponse.ok(plans.get(current.require(r),id));
  }
  @PostMapping("/plans") public ApiResponse<Plan> createPlan(HttpServletRequest r,@Valid @RequestBody PlanInput input) {
    return ApiResponse.ok(plans.create(current.require(r),input));
  }
  @PutMapping("/plans/{id}") public ApiResponse<Plan> updatePlan(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody PlanInput input) {
    return ApiResponse.ok(plans.update(current.require(r),id,input));
  }
  @DeleteMapping("/plans/{id}") public ApiResponse<Void> archive(HttpServletRequest r,@PathVariable String id) {
    plans.archive(current.require(r),id);return ApiResponse.ok(null);
  }
  @PostMapping("/plans/{id}/tasks") public ApiResponse<Task> attach(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody TaskInput input) {
    return ApiResponse.ok(plans.add(current.require(r),id,input));
  }
  @PostMapping("/plans/generate") public ApiResponse<Generation> generate(HttpServletRequest r,@Valid @RequestBody Generate input) {
    return ApiResponse.ok(plans.generate(current.require(r),input.requestId().toString(),input.input(),Origin.AI));
  }
  @GetMapping("/plans/generations") public ApiResponse<List<Generation>> generations(HttpServletRequest r) {
    return ApiResponse.ok(plans.generations(current.require(r)));
  }
  @GetMapping("/plans/generations/{id}") public ApiResponse<Generation> generation(HttpServletRequest r,@PathVariable UUID id) {
    return ApiResponse.ok(plans.draft(current.require(r),id.toString()));
  }
  @DeleteMapping("/plans/generations/{id}") public ApiResponse<Void> cancel(HttpServletRequest r,@PathVariable UUID id) {
    plans.cancel(current.require(r),id.toString());return ApiResponse.ok(null);
  }
  @PostMapping("/plans/confirm") public ApiResponse<Plan> confirm(HttpServletRequest r,@Valid @RequestBody Confirm input) {
    return ApiResponse.ok(plans.confirm(current.require(r),input));
  }
  @GetMapping("/routine") public ApiResponse<Routine> routine(HttpServletRequest r) {
    return ApiResponse.ok(routines.get(current.require(r)));
  }
  @PutMapping("/routine") public ApiResponse<Routine> saveRoutine(HttpServletRequest r,@Valid @RequestBody Routine input) {
    return ApiResponse.ok(routines.save(current.require(r),input));
  }
}
