package com.studyflow.ocr;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/ocr")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class OcrController {
  private final CurrentUser current;
  private final OcrService service;

  public OcrController(CurrentUser current, OcrService service) {
    this.current = current;
    this.service = service;
  }

  @GetMapping("/capabilities")
  public ApiResponse<?> capabilities(HttpServletRequest request) {
    current.require(request);
    return ApiResponse.ok(service.capabilities());
  }

  @PostMapping("/files")
  public ApiResponse<?> upload(HttpServletRequest request, @RequestParam("file") MultipartFile file)
      throws IOException {
    return ApiResponse.ok(Map.of("id", service.upload(current.require(request), file)));
  }

  @PostMapping("/tasks")
  public ApiResponse<?> create(HttpServletRequest request, @RequestBody OcrService.Settings settings) {
    return ApiResponse.ok(service.create(current.require(request), settings));
  }

  @GetMapping("/tasks/{id}")
  public ApiResponse<?> task(HttpServletRequest request, @PathVariable String id) {
    return ApiResponse.ok(service.task(current.require(request), id));
  }

  @GetMapping("/tasks/{id}/result")
  public ApiResponse<?> result(HttpServletRequest request, @PathVariable String id) {
    return ApiResponse.ok(service.result(current.require(request), id));
  }
}
