package com.studyflow.knowledge.controller;

import com.studyflow.chat.dto.ChatDtos.CompletionRequest;
import com.studyflow.chat.service.ChatService;
import com.studyflow.common.*;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.knowledge.dto.KnowledgeRequests.*;
import com.studyflow.knowledge.service.*;
import com.studyflow.notification.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class KnowledgeController {
  private final KnowledgeService service;
  private final CurrentUser users;
  private final RetrievalService retrieval;
  private final ChatService chats;
  private final NotificationService notifications;
  public KnowledgeController(KnowledgeService service,CurrentUser users,RetrievalService retrieval,ChatService chats,NotificationService notifications) {
    this.notifications=notifications;
    this.service=service;this.users=users;this.retrieval=retrieval;this.chats=chats;
  }
  @GetMapping("/knowledge-bases") public Object list(HttpServletRequest r,@RequestParam(defaultValue="") String keyword,
      @RequestParam(defaultValue="") String category,@RequestParam(defaultValue="updated") String sort,
      @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="24") int pageSize) {
    return ApiResponse.ok(service.list(users.require(r),keyword,category,sort,page,pageSize));
  }
  @GetMapping("/knowledge-bases/statistics") public Object stats(HttpServletRequest r) { return ApiResponse.ok(service.stats(users.require(r))); }
  @GetMapping("/knowledge-bases/ocr-records") public Object ocr(HttpServletRequest r,@RequestParam(defaultValue="1") int page) {
    return ApiResponse.ok(service.ocrRecords(users.require(r),page));
  }
  @PostMapping("/knowledge-bases/{id}/imports/notes/{note}") public Object note(HttpServletRequest r,@PathVariable String id,@PathVariable String note) {
    return ApiResponse.ok(service.importNote(users.require(r),id,note));
  }
  @PostMapping("/knowledge-bases/{id}/imports/ocr/{document}") public Object ocr(HttpServletRequest r,@PathVariable String id,@PathVariable String document) {
    return ApiResponse.ok(service.importOcr(users.require(r),id,document));
  }
  @GetMapping("/knowledge-bases/events") public Object events(HttpServletRequest r) { return ApiResponse.ok(notifications.events(users.require(r))); }
  @GetMapping("/knowledge-bases/attachments") public Object files(HttpServletRequest r,@RequestParam(defaultValue="0") int offset) { return ApiResponse.ok(service.attachments(users.require(r),offset)); }
  @GetMapping("/knowledge-bases/{id}") public Object get(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.get(users.require(r),id)); }
  @PostMapping("/knowledge-bases") public Object create(HttpServletRequest r,@Valid @RequestBody Settings body) { return ApiResponse.ok(service.save(users.require(r),null,body)); }
  @RequestMapping(value="/knowledge-bases/{id}",method={RequestMethod.PUT,RequestMethod.PATCH})
  public Object update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Settings body) { return ApiResponse.ok(service.save(users.require(r),id,body)); }
  @DeleteMapping("/knowledge-bases/{id}") public Object remove(HttpServletRequest r,@PathVariable String id) { service.remove(users.require(r),id);return ApiResponse.ok(null); }
  @PostMapping("/knowledge-bases/{id}/reindex") public Object rebuild(HttpServletRequest r,@PathVariable String id) { service.rebuild(users.require(r),id);return ApiResponse.ok(null); }
  @GetMapping("/knowledge-bases/{id}/documents") public Object docs(HttpServletRequest r,@PathVariable String id,
      @RequestParam(defaultValue="") String keyword,@RequestParam(defaultValue="") String type,@RequestParam(defaultValue="") String status,
      @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="30") int pageSize) {
    return ApiResponse.ok(service.documents(users.require(r),id,keyword,type,status,page,pageSize));
  }
  @PostMapping("/knowledge-bases/{id}/documents") public Object attach(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Import body) {
    return ApiResponse.ok(service.attach(users.require(r),id,body));
  }
  @PostMapping("/knowledge-bases/{id}/documents/batch") public Object batch(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Batch body) {
    return ApiResponse.ok(service.batch(users.require(r),id,body));
  }
  @GetMapping({"/knowledge-documents/{id}","/knowledge-tasks/{id}"}) public Object doc(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.document(users.require(r),id)); }
  @GetMapping("/knowledge-documents/{id}/index-check") public Object check(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.checkIndex(users.require(r),id)); }
  @PatchMapping("/knowledge-documents/{id}") public Object rename(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Rename body) { return ApiResponse.ok(service.rename(users.require(r),id,body)); }
  @DeleteMapping("/knowledge-documents/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.action(users.require(r),id,"delete",null);return ApiResponse.ok(null); }
  @PostMapping({"/knowledge-documents/{id}/{action:reindex|reparse|scan}","/knowledge-tasks/{id}/{action:retry|cancel}"})
  public Object job(HttpServletRequest r,@PathVariable String id,@PathVariable String action,@RequestParam(required=false) String version) {
    service.action(users.require(r),id,action,version);return ApiResponse.ok(null);
  }
  @GetMapping({"/knowledge-documents/{id}/chunks","/knowledge-documents/{id}/preview"})
  public Object chunks(HttpServletRequest r,@PathVariable String id,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize) {
    return ApiResponse.ok(service.chunks(users.require(r),id,page,pageSize));
  }
  @GetMapping("/knowledge-documents/{id}/download") public ResponseEntity<?> download(HttpServletRequest r,@PathVariable String id) {
    var file=service.download(users.require(r),id);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
        .header("Content-Disposition",ContentDisposition.attachment().filename(file.info().name(),StandardCharsets.UTF_8).build().toString())
        .contentType(MediaType.APPLICATION_OCTET_STREAM).body(new FileSystemResource(file.path()));
  }
  @PostMapping("/knowledge/retrieve") public Object multi(HttpServletRequest r,@Valid @RequestBody Multi body) {
    return ApiResponse.ok(retrieval.retrieve(users.require(r),body.baseIds(),body.query()));
  }
  @PostMapping("/knowledge-bases/{id}/retrieve") public Object retrieve(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Query body) {
    return ApiResponse.ok(retrieval.retrieve(users.require(r),List.of(id),body));
  }
  @PostMapping(value="/knowledge-bases/{id}/chat",produces="text/event-stream")
  public SseEmitter chat(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody CompletionRequest body) {
    if(body.knowledge()==null || !List.of(id).equals(body.knowledge().baseIds())) throw ApiException.invalid("请指定当前知识库");
    return chats.stream(users.require(r),body);
  }
}
