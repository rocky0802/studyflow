package com.studyflow.recording.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.recording.dto.RecordingDtos.CreateRequest;
import com.studyflow.recording.dto.RecordingDtos.ExportRequest;
import com.studyflow.recording.dto.RecordingDtos.SummaryRequest;
import com.studyflow.recording.dto.RecordingDtos.TranscriptionRequest;
import com.studyflow.recording.dto.RecordingDtos.UpdateRequest;
import com.studyflow.recording.service.RecordingService;
import com.studyflow.recording.vo.RecordingView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 录音模块入口：只做路由、身份、参数校验与响应转换，业务在 RecordingService。 */
@RestController
@RequestMapping("/api/recordings")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class RecordingController {
  private final CurrentUser current;
  private final RecordingService recordings;

  public RecordingController(CurrentUser current, RecordingService recordings) {
    this.current = current; this.recordings = recordings;
  }

  @GetMapping("/capabilities")
  public ApiResponse<RecordingView.Capabilities> capabilities(HttpServletRequest request) {
    return ApiResponse.ok(recordings.capabilities(current.require(request)));
  }

  @GetMapping("/statistics")
  public ApiResponse<RecordingView.Statistics> statistics(HttpServletRequest request) {
    return ApiResponse.ok(recordings.statistics(current.require(request)));
  }

  @PostMapping
  public ApiResponse<RecordingView> create(HttpServletRequest request, @Valid @RequestBody CreateRequest body) {
    return ApiResponse.ok(recordings.create(current.require(request), body));
  }

  @GetMapping
  public ApiResponse<List<RecordingView>> list(HttpServletRequest request,
      @RequestParam(defaultValue = "") String keyword,
      @RequestParam(defaultValue = "") String scene,
      @RequestParam(defaultValue = "100") int limit) {
    return ApiResponse.ok(recordings.list(current.require(request), keyword, scene, limit));
  }

  @GetMapping("/{id}")
  public ApiResponse<RecordingView> detail(HttpServletRequest request, @PathVariable String id) {
    return ApiResponse.ok(recordings.detail(current.require(request), id));
  }

  @PatchMapping("/{id}")
  public ApiResponse<RecordingView> update(HttpServletRequest request, @PathVariable String id,
      @Valid @RequestBody UpdateRequest body) {
    return ApiResponse.ok(recordings.update(current.require(request), id, body));
  }

  @DeleteMapping("/{id}")
  public ApiResponse<Boolean> delete(HttpServletRequest request, @PathVariable String id) {
    recordings.delete(current.require(request), id);
    return ApiResponse.ok(true);
  }

  /** 前端直接 POST 音频二进制体（Blob），这里流式落盘，不经过 multipart 解析。 */
  @PostMapping("/{id}/audio")
  public ApiResponse<RecordingView> upload(HttpServletRequest request, @PathVariable String id) throws IOException {
    long user = current.require(request);
    try (InputStream audio = request.getInputStream()) {
      return ApiResponse.ok(recordings.upload(user, id, audio,
          request.getHeader(HttpHeaders.CONTENT_TYPE) == null ? "" : request.getHeader(HttpHeaders.CONTENT_TYPE)));
    }
  }

  @GetMapping("/{id}/audio")
  public ResponseEntity<Resource> audio(HttpServletRequest request, @PathVariable String id) {
    long user = current.require(request);
    var file = recordings.audioFile(user, id);
    String mime = recordings.audioMime(user, id);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(mime))
        .cacheControl(CacheControl.noStore())
        .header(HttpHeaders.ACCEPT_RANGES, "bytes")
        .body(new FileSystemResource(file));
  }

  @PostMapping("/{id}/transcription")
  public ApiResponse<RecordingView> transcribe(HttpServletRequest request, @PathVariable String id,
      @RequestBody(required = false) TranscriptionRequest body) {
    return ApiResponse.ok(recordings.transcribe(current.require(request), id, body == null ? null : body.language()));
  }

  @PostMapping("/{id}/ai/summary")
  public ApiResponse<RecordingView> summarize(HttpServletRequest request, @PathVariable String id,
      @RequestBody(required = false) SummaryRequest body) {
    return ApiResponse.ok(recordings.summarize(current.require(request), id));
  }

  @PostMapping("/{id}/export")
  public ResponseEntity<byte[]> export(HttpServletRequest request, @PathVariable String id,
      @RequestBody(required = false) ExportRequest body) {
    RecordingService.ExportResult result = recordings.export(current.require(request), id,
        body == null ? null : body.format());
    String encodedName = URLEncoder.encode(result.filename(), StandardCharsets.UTF_8).replace("+", "%20");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(result.contentType()))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName)
        .body(result.content());
  }
}
