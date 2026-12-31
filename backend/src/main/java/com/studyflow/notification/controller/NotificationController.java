package com.studyflow.notification.controller;

import com.studyflow.common.*;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.notification.NotificationService;
import com.studyflow.notification.dto.NotificationRequests.*;
import static com.studyflow.notification.NotificationService.Operation.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/notifications")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class NotificationController {
  private final CurrentUser users;
  private final NotificationService service;
  private final com.studyflow.notification.service.NotificationStream stream;
  @GetMapping(value="/stream",produces="text/event-stream")
  public org.springframework.web.servlet.mvc.method.annotation.SseEmitter stream(HttpServletRequest r,jakarta.servlet.http.HttpServletResponse response) {
    response.setHeader("Cache-Control","no-store");response.setHeader("X-Accel-Buffering","no");
    return stream.connect(users.session(r));
  }
  public NotificationController(CurrentUser users,NotificationService service,com.studyflow.notification.service.NotificationStream stream) {
    this.users=users;this.service=service;this.stream=stream;
  }
  @GetMapping public Object list(HttpServletRequest r,@Valid @ModelAttribute Filter filter) {
    return ApiResponse.ok(service.list(users.require(r),filter));
  }
  @GetMapping({"/summary","/statistics"}) public Object summary(HttpServletRequest r) { return ApiResponse.ok(service.summary(users.require(r))); }
  @GetMapping("/unread-count") public Object unread(HttpServletRequest r) { return ApiResponse.ok(Map.of("unreadCount",service.summary(users.require(r)).unreadCount())); }
  @GetMapping("/{id}") public Object detail(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.detail(users.require(r),id)); }
  @PatchMapping("/{id}/{op:read|unread}") public Object read(HttpServletRequest r,@PathVariable String id,@PathVariable String op) {
    service.change(users.require(r),op.equals("read")?READ:UNREAD,List.of(id));return ApiResponse.ok(null);
  }
  @RequestMapping(value="/read-all",method={RequestMethod.POST,RequestMethod.PATCH}) public Object all(HttpServletRequest r) {
    service.change(users.require(r),READ_ALL,List.of());return ApiResponse.ok(null);
  }
  @PostMapping("/batch-{op:read|unread|delete}") public Object batch(HttpServletRequest r,@PathVariable String op,@Valid @RequestBody Batch batch) {
    service.change(users.require(r),NotificationService.Operation.valueOf(op.toUpperCase(Locale.ROOT)),batch.ids());return ApiResponse.ok(null);
  }
  @DeleteMapping("/{id}") public Object remove(HttpServletRequest r,@PathVariable String id) {
    service.change(users.require(r),DELETE,List.of(id));return ApiResponse.ok(null);
  }
  @DeleteMapping("/read") public Object clearRead(HttpServletRequest r) {
    service.change(users.require(r),DELETE_READ,List.of());return ApiResponse.ok(null);
  }
  @DeleteMapping("/all") public Object clear(HttpServletRequest r,@RequestParam(defaultValue="false") boolean confirm) {
    if(!confirm) throw ApiException.invalid("请确认删除全部消息");
    service.change(users.require(r),DELETE_ALL,List.of());return ApiResponse.ok(null);
  }
}
