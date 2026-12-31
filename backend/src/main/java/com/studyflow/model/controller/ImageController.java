package com.studyflow.model.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.model.dto.ImageGenerationRequestDTO;
import com.studyflow.model.service.ImageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

@RestController
@RequestMapping("/api/ai/images")
public class ImageController {
  private final CurrentUser users;
  private final ImageService images;
  public ImageController(CurrentUser users,ImageService images) { this.users=users;this.images=images; }

  @PostMapping("/generations")
  public Object generate(HttpServletRequest request,@Valid @RequestBody ImageGenerationRequestDTO body) {
    return ApiResponse.ok(images.submit(users.require(request),body,null,null));
  }
  @PostMapping(value="/edits",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
  public Object edit(HttpServletRequest request,@Valid @RequestPart("request") ImageGenerationRequestDTO body,
      @RequestPart("image") List<MultipartFile> files,@RequestPart(value="mask",required=false) MultipartFile mask) {
    return ApiResponse.ok(images.submit(users.require(request),body,files,mask));
  }
  @GetMapping("/tasks/{id}") public Object task(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(images.get(users.require(request),id));
  }
  @PostMapping("/tasks/{id}/cancel") public Object cancel(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(images.cancel(users.require(request),id));
  }
  @GetMapping("/history") public Object history(HttpServletRequest request,@RequestParam(required=false) String conversationId) {
    return ApiResponse.ok(images.history(users.require(request),conversationId));
  }
  @GetMapping("/files/{task}/{id}") public ResponseEntity<?> file(HttpServletRequest request,@PathVariable String task,@PathVariable String id) {
    var download=images.file(users.require(request),task,id);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
        .contentType(MediaType.parseMediaType(download.mime())).body(download.resource());
  }
}
