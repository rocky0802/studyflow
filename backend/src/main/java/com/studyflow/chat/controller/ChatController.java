package com.studyflow.chat.controller;

import com.studyflow.chat.dto.ChatDtos.*;
import com.studyflow.chat.dto.ChatTools;
import com.studyflow.chat.service.ChatService;
import com.studyflow.chat.dto.DispatchRequest;
import com.studyflow.chat.router.MultimodalRouter;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/chat")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class ChatController {
  private final ChatService service;private final CurrentUser users;
  private final MultimodalRouter router;
  @org.springframework.beans.factory.annotation.Autowired private com.studyflow.chat.service.ChatToolService tools;
  @GetMapping("/tools") public Object settings(HttpServletRequest r){return ApiResponse.ok(tools.get(users.require(r)));}
  @PutMapping("/tools") public Object save(HttpServletRequest r,@Valid @RequestBody ChatTools.Settings input){return ApiResponse.ok(tools.save(users.require(r),input));}
  @PutMapping("/tools/search") public Object saveSearch(HttpServletRequest r,@Valid @RequestBody ChatTools.Settings input){return ApiResponse.ok(tools.saveSearch(users.require(r),input));}
  @PutMapping("/tools/optimizer") public Object saveOptimizer(HttpServletRequest r,@Valid @RequestBody ChatTools.OptimizerSettings input){return ApiResponse.ok(tools.saveOptimizer(users.require(r),input));}
  @PostMapping("/tools/search/test") public Object testSearch(HttpServletRequest r,@Valid @RequestBody(required=false) ChatTools.Settings input){return ApiResponse.ok(tools.test(users.require(r),input));}
  @PostMapping("/prompt/optimize") public Object optimizePrompt(HttpServletRequest r,@Valid @RequestBody ChatTools.PromptOptimizeRequest input){return ApiResponse.ok(tools.optimize(users.require(r),input));}
  @PostMapping("/tools/test") public Object test(HttpServletRequest r){return ApiResponse.ok(tools.search(users.require(r),"Java documentation",new com.studyflow.model.client.CallControl()).size());}
  @PostMapping("/optimize") public Object optimize(HttpServletRequest r,@Valid @RequestBody ChatTools.Optimize input){return ApiResponse.ok(java.util.Map.of("content",tools.optimize(users.require(r),input)));}
  public ChatController(ChatService service,CurrentUser users,MultimodalRouter router) { this.service=service;this.users=users;this.router=router; }
  @PostMapping("/dispatch") public Object dispatch(HttpServletRequest r,@Valid @RequestBody DispatchRequest request) {
    return ApiResponse.ok(router.dispatch(users.require(r),request));
  }
  @PostMapping("/attachments/{id}/transcribe") public Object transcribe(HttpServletRequest r,@PathVariable String id,@RequestParam(required=false) String modelConfigId) {
    return ApiResponse.ok(router.transcribe(users.require(r),id,modelConfigId));
  }
  @GetMapping("/conversations") public Object list(HttpServletRequest r,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="50") int pageSize,@RequestParam(required=false) String keyword) { return ApiResponse.ok(service.list(users.require(r),keyword,page,pageSize)); }
  @PostMapping("/conversations") public Object create(HttpServletRequest r,@Valid @RequestBody ConversationRequest b) { return ApiResponse.ok(service.create(users.require(r),b)); }
  @GetMapping("/conversations/{id}") public Object get(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.get(users.require(r),id)); }
  @PatchMapping("/conversations/{id}") public Object patch(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody ConversationRequest b) { return ApiResponse.ok(service.update(users.require(r),id,b)); }
  @DeleteMapping("/conversations/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.delete(users.require(r),id);return ApiResponse.ok(null); }
  @GetMapping("/conversations/{id}/messages") public Object messages(HttpServletRequest r,@PathVariable String id,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="100") int pageSize) { return ApiResponse.ok(service.messages(users.require(r),id,page,pageSize)); }
  @PostMapping("/completions") public Object completion(HttpServletRequest r,@Valid @RequestBody CompletionRequest b) { return ApiResponse.ok(service.complete(users.require(r),b)); }
  @PostMapping(value="/stream",produces="text/event-stream") public SseEmitter stream(HttpServletRequest r,@Valid @RequestBody CompletionRequest b) { return service.stream(users.require(r),b); }
  @PostMapping("/stop") public Object stop(HttpServletRequest r,@Valid @RequestBody StopRequest b) { service.stop(users.require(r),b.taskId());return ApiResponse.ok(null); }
  @GetMapping("/conversations/{id}/generation") public Object snapshot(HttpServletRequest r,@PathVariable String id,@RequestParam String taskId) {
    return ApiResponse.ok(service.snapshot(users.require(r),id,taskId));
  }
  @PostMapping(value="/regenerate",produces="text/event-stream") public SseEmitter regenerate(HttpServletRequest r,@Valid @RequestBody RegenerateRequest b) { return service.regenerate(users.require(r),b); }
  @PostMapping(value="/messages/{id}/edit",produces="text/event-stream") public SseEmitter edit(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody EditRequest b) { return service.edit(users.require(r),id,b); }
}
