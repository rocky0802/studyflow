package com.studyflow.chat.controller;

import com.studyflow.chat.dto.ChatDtos.*;
import com.studyflow.chat.service.ChatService;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/chat")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class ChatController {
  private final ChatService service;private final CurrentUser users;
  public ChatController(ChatService service,CurrentUser users) { this.service=service;this.users=users; }
  @GetMapping("/conversations") public Object list(HttpServletRequest r,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="50") int pageSize,@RequestParam(required=false) String keyword) { return ApiResponse.ok(service.list(users.require(r),keyword,page,pageSize)); }
  @PostMapping("/conversations") public Object create(HttpServletRequest r,@Valid @RequestBody ConversationRequest b) { return ApiResponse.ok(service.create(users.require(r),b)); }
  @GetMapping("/conversations/{id}") public Object get(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.get(users.require(r),id)); }
  @PatchMapping("/conversations/{id}") public Object patch(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody ConversationRequest b) { return ApiResponse.ok(service.update(users.require(r),id,b)); }
  @DeleteMapping("/conversations/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.delete(users.require(r),id);return ApiResponse.ok(null); }
  @GetMapping("/conversations/{id}/messages") public Object messages(HttpServletRequest r,@PathVariable String id,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="100") int pageSize) { return ApiResponse.ok(service.messages(users.require(r),id,page,pageSize)); }
  @PostMapping("/completions") public Object completion(HttpServletRequest r,@Valid @RequestBody CompletionRequest b) { return ApiResponse.ok(service.complete(users.require(r),b)); }
  @PostMapping(value="/stream",produces="text/event-stream") public SseEmitter stream(HttpServletRequest r,@Valid @RequestBody CompletionRequest b) { return service.stream(users.require(r),b); }
  @PostMapping("/stop") public Object stop(HttpServletRequest r,@Valid @RequestBody StopRequest b) { service.stop(users.require(r),b.taskId());return ApiResponse.ok(null); }
  @PostMapping(value="/regenerate",produces="text/event-stream") public SseEmitter regenerate(HttpServletRequest r,@Valid @RequestBody RegenerateRequest b) { return service.regenerate(users.require(r),b); }
  @PostMapping(value="/messages/{id}/edit",produces="text/event-stream") public SseEmitter edit(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody EditRequest b) { return service.edit(users.require(r),id,b); }
}
