package com.studyflow.tasks;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/tasks")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class ScheduledTaskController {
  private final CurrentUser current; private final ScheduledTaskService service;
  public ScheduledTaskController(CurrentUser current,ScheduledTaskService service){this.current=current;this.service=service;}
  @GetMapping public ApiResponse<Map<String,Object>> list(HttpServletRequest r,@RequestParam(defaultValue="")String search,@RequestParam(defaultValue="")String type,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="1")int page,@RequestParam(defaultValue="10")int pageSize){return ApiResponse.ok(service.list(current.require(r),search,type,status,page,pageSize));}
  @GetMapping("/{id}") public ApiResponse<Map<String,Object>> get(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(service.get(current.require(r),id));}
  @PostMapping public ApiResponse<Map<String,Object>> create(HttpServletRequest r,@RequestBody Map<String,Object> body){return ApiResponse.ok(service.save(current.require(r),null,body));}
  @PutMapping("/{id}") public ApiResponse<Map<String,Object>> update(HttpServletRequest r,@PathVariable String id,@RequestBody Map<String,Object> body){return ApiResponse.ok(service.save(current.require(r),id,body));}
  @DeleteMapping("/{id}") public ApiResponse<Void> delete(HttpServletRequest r,@PathVariable String id){service.remove(current.require(r),id);return ApiResponse.ok(null);}
  @PatchMapping("/{id}/status") public ApiResponse<Map<String,Object>> status(HttpServletRequest r,@PathVariable String id,@RequestBody Status body){return ApiResponse.ok(service.setEnabled(current.require(r),id,body.enabled()));}
  @PostMapping("/{id}/enable") public ApiResponse<Map<String,Object>> enable(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(service.setEnabled(current.require(r),id,true));}
  @PostMapping("/{id}/pause") public ApiResponse<Map<String,Object>> pause(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(service.setEnabled(current.require(r),id,false));}
  @PostMapping("/{id}/run") public ApiResponse<Map<String,Object>> run(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(service.run(current.require(r),id));}
  @PostMapping("/{id}/duplicate") public ApiResponse<Map<String,Object>> duplicate(HttpServletRequest r,@PathVariable String id){Map<String,Object>copy=new LinkedHashMap<>(service.get(current.require(r),id));copy.remove("id");copy.put("name",String.valueOf(copy.get("name"))+"（副本）");copy.put("enabled",false);return ApiResponse.ok(service.save(current.require(r),null,copy));}
  @GetMapping("/statistics") public ApiResponse<Map<String,Object>> statistics(HttpServletRequest r){return ApiResponse.ok(service.statistics(current.require(r)));}
  @GetMapping("/executions") public ApiResponse<List<Map<String,Object>>> executions(HttpServletRequest r,@RequestParam(defaultValue="")String search,@RequestParam(defaultValue="")String status){return ApiResponse.ok(service.executions(current.require(r),search,status));}
  @GetMapping("/executions/{id}") public ApiResponse<Map<String,Object>> execution(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(service.execution(current.require(r),id));}
  @PostMapping("/executions/{id}/retry") public ApiResponse<Map<String,Object>> retry(HttpServletRequest r,@PathVariable String id){Map<String,Object> old=service.execution(current.require(r),id);return ApiResponse.ok(service.run(current.require(r),String.valueOf(old.get("taskId"))));}
  @GetMapping("/templates") public ApiResponse<List<Map<String,Object>>> templates(HttpServletRequest r){return ApiResponse.ok(service.templates(current.require(r)));}
  @PostMapping("/schedule/preview") public ApiResponse<List<String>> preview(@RequestBody Map<String,Object> body){return ApiResponse.ok(service.preview(body));}
  @GetMapping("/calendar") public ApiResponse<List<Map<String,Object>>> calendar(HttpServletRequest r,@RequestParam String from,@RequestParam String to){return ApiResponse.ok(service.calendar(current.require(r),Instant.parse(from),Instant.parse(to)));}
  @PostMapping("/cron/validate") public ApiResponse<Map<String,Object>> cron(@RequestBody Cron body){TaskScheduleCalculator.validateCron(body.expression());return ApiResponse.ok(Map.of("valid",true));}
  @PostMapping("/batch") public ApiResponse<Void> batch(HttpServletRequest r,@RequestBody Batch body){long user=current.require(r);for(String id:body.ids()){if("delete".equals(body.action()))service.remove(user,id);else service.setEnabled(user,id,"enable".equals(body.action()));}return ApiResponse.ok(null);}
  public record Status(boolean enabled){} public record Cron(@NotBlank String expression){} public record Batch(List<String> ids,@NotBlank String action){}
}
