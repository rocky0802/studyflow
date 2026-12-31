package com.studyflow.ocr;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ocr")
class OcrController {
  private static final String KEY = "Idempotency-Key";
  private final CurrentUser users;
  private final OcrService ocr;

  OcrController(CurrentUser users,OcrService ocr) { this.users=users;this.ocr=ocr; }

  @GetMapping("/capabilities")
  ApiResponse<?> capabilities(HttpServletRequest request) { return ApiResponse.ok(ocr.capabilities(users.require(request))); }

  @GetMapping("/engines")
  ApiResponse<?> engines(HttpServletRequest request) { return ApiResponse.ok(ocr.engines(users.require(request))); }

  @PostMapping("/engines/{id}/test")
  ApiResponse<?> test(HttpServletRequest request,@PathVariable String id,@RequestHeader(KEY) String key,
      @RequestBody OcrService.Test body) {
    return ApiResponse.ok(ocr.view(ocr.probe(users.require(request),id,key,body)));
  }

  @PostMapping(value="/files",consumes=MediaType.APPLICATION_OCTET_STREAM_VALUE)
  ApiResponse<?> upload(HttpServletRequest request,@RequestHeader(KEY) String key,
      @RequestParam(defaultValue="image") String filename) throws IOException {
    long user=users.require(request);
    return ApiResponse.ok(Map.of("id",ocr.upload(user,key,filename,request.getContentLengthLong(),request.getInputStream())));
  }

  @GetMapping("/files/{id}")
  ResponseEntity<byte[]> image(HttpServletRequest request,@PathVariable String id) {
    var file=ocr.image(users.require(request),id);
    return binary(file.name(),file.mime(),file.bytes(),false);
  }

  @PostMapping("/tasks")
  ApiResponse<?> create(HttpServletRequest request,@RequestHeader(KEY) String key,@RequestBody OcrService.Submit body) {
    return ApiResponse.ok(ocr.view(ocr.create(users.require(request),key,body)));
  }

  @GetMapping({"/tasks","/history"})
  ApiResponse<?> history(HttpServletRequest request,@RequestParam(defaultValue="1") int page,
      @RequestParam(defaultValue="10") int pageSize,@RequestParam(required=false) String keyword,
      @RequestParam(required=false) String mode,@RequestParam(required=false) String status,@RequestParam(required=false) String date,
      @RequestParam(required=false) String engineId) {
    return ApiResponse.ok(ocr.history(users.require(request),page,pageSize,keyword,mode,status,date,engineId));
  }

  @GetMapping("/history/engines")
  ApiResponse<?> historyEngines(HttpServletRequest request) { return ApiResponse.ok(ocr.historyEngines(users.require(request))); }

  @GetMapping("/tasks/{id}")
  ApiResponse<?> task(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(ocr.view(ocr.task(users.require(request),id)));
  }

  record Consent(boolean consent) {}

  @PostMapping("/tasks/{id}/retry")
  ApiResponse<?> retry(HttpServletRequest request,@PathVariable String id,@RequestHeader(KEY) String key,@RequestBody Consent body) {
    return ApiResponse.ok(ocr.view(ocr.retry(users.require(request),id,key,body.consent())));
  }

  @PostMapping("/tasks/{id}/cancel")
  ApiResponse<?> cancel(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(ocr.view(ocr.cancel(users.require(request),id)));
  }

  @GetMapping({"/tasks/{id}/result","/history/{id}"})
  ApiResponse<?> result(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(ocr.result(users.require(request),id));
  }

  @PatchMapping({"/tasks/{id}/result","/history/{id}"})
  ApiResponse<?> edit(HttpServletRequest request,@PathVariable String id,@RequestBody ObjectNode body) {
    return ApiResponse.ok(ocr.edit(users.require(request),id,body));
  }

  @DeleteMapping({"/tasks/{id}","/history/{id}"})
  ResponseEntity<Void> remove(HttpServletRequest request,@PathVariable String id,
      @RequestParam(defaultValue="true") boolean deleteSource) {
    ocr.remove(users.require(request),id,deleteSource);
    return ResponseEntity.noContent().build();
  }

  @GetMapping({"/tasks/{id}/export","/history/{id}/export"})
  ResponseEntity<byte[]> export(HttpServletRequest request,@PathVariable String id,@RequestParam String format) {
    var file=ocr.export(users.require(request),id,format);
    return binary(file.name(),file.mime(),file.content(),true);
  }

  @GetMapping("/statistics")
  ApiResponse<?> statistics(HttpServletRequest request) { return ApiResponse.ok(ocr.statistics(users.require(request))); }

  private ResponseEntity<byte[]> binary(String name,String mime,byte[] content,boolean attachment) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(mime))
        .header("X-Content-Type-Options","nosniff")
        .header(HttpHeaders.CONTENT_DISPOSITION,(attachment?ContentDisposition.attachment():ContentDisposition.inline())
            .filename(name,StandardCharsets.UTF_8).build().toString()).body(content);
  }
}
