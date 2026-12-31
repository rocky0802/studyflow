package com.studyflow.attachment.controller;

import com.studyflow.attachment.service.AttachmentService;
import com.studyflow.common.*;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/chat/attachments")
public class AttachmentController {
  private final AttachmentService service;
  private final CurrentUser users;
  public AttachmentController(AttachmentService service,CurrentUser users) { this.service=service;this.users=users; }
  @GetMapping("/limits") public Object limits(HttpServletRequest r) { users.require(r);return ApiResponse.ok(service.limits()); }
  @PostMapping(consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
  public Object upload(HttpServletRequest r,@RequestParam String name) throws IOException {
    return ApiResponse.ok(service.upload(users.require(r),name,r.getInputStream()));
  }
  @GetMapping("/{id}") public Object get(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.get(users.require(r),id)); }
  @GetMapping("/{id}/pages/{number}") public ResponseEntity<byte[]> page(HttpServletRequest r,@PathVariable String id,@PathVariable int number) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
        .body(service.page(users.require(r),id,number));
  }
  @DeleteMapping("/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.remove(users.require(r),id);return ApiResponse.ok(null); }
  @GetMapping("/{id}/file") public ResponseEntity<?> file(HttpServletRequest r,@PathVariable String id) {
    var file=service.download(users.require(r),id);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
        .header("Content-Disposition",ContentDisposition.attachment().filename(file.info().name(),StandardCharsets.UTF_8).build().toString())
        .contentType(MediaType.parseMediaType(file.info().mime())).body(new FileSystemResource(file.path()));
  }
}
