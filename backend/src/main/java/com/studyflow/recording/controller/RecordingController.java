package com.studyflow.recording.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.recording.dto.RecordingDtos.*;
import com.studyflow.recording.service.RecordingService;
import com.studyflow.recording.vo.RecordingView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.*;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/recordings")
public class RecordingController {
  private final CurrentUser current;
  private final RecordingService recordings;
  public RecordingController(CurrentUser current,RecordingService recordings) {this.current=current;this.recordings=recordings;}
  @GetMapping("/capabilities") public ApiResponse<RecordingView.Capabilities> capabilities(HttpServletRequest request) {
    return ApiResponse.ok(recordings.capabilities(current.require(request)));
  }
  @GetMapping("/statistics") public ApiResponse<RecordingView.Statistics> statistics(HttpServletRequest request) {
    return ApiResponse.ok(recordings.statistics(current.require(request)));
  }
  @GetMapping public ApiResponse<List<RecordingView>> list(HttpServletRequest request,@RequestParam(required=false) String keyword,
      @RequestParam(required=false) String scene,@RequestParam(defaultValue="100") int limit,@RequestParam(defaultValue="0") int offset) {
    return ApiResponse.ok(recordings.list(current.require(request),keyword,scene,limit,offset));
  }
  @PostMapping public ApiResponse<RecordingView> create(HttpServletRequest request,@Valid @RequestBody Create body) {
    return ApiResponse.ok(recordings.create(current.require(request),body));
  }
  @GetMapping("/{id}") public ApiResponse<RecordingView> detail(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(recordings.detail(current.require(request),id));
  }
  @PatchMapping("/{id}") public ApiResponse<RecordingView> edit(HttpServletRequest request,@PathVariable String id,@Valid @RequestBody Edit changes) {
    return ApiResponse.ok(recordings.edit(current.require(request),id,changes));
  }
  @DeleteMapping("/{id}") public ApiResponse<Boolean> remove(HttpServletRequest request,@PathVariable String id) {
    recordings.delete(current.require(request),id);return ApiResponse.ok(true);
  }
  @PostMapping("/{id}/audio") public ApiResponse<RecordingView> upload(HttpServletRequest request,@PathVariable String id) throws IOException {
    return ApiResponse.ok(recordings.upload(current.require(request),id,request.getInputStream()));
  }
  @GetMapping("/{id}/audio") public ResponseEntity<FileSystemResource> audio(HttpServletRequest request,@PathVariable String id) {
    var a=recordings.audio(current.require(request),id);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(a.mime()))
        .header(HttpHeaders.CONTENT_DISPOSITION,"inline; filename=recording."+a.extension()).body(new FileSystemResource(a.path()));
  }
  @PostMapping("/{id}/transcription") public ApiResponse<RecordingView> transcribe(HttpServletRequest request,@PathVariable String id,@RequestBody(required=false) Task task) {
    return ApiResponse.ok(recordings.start(current.require(request),id,"transcription",task));
  }
  @PostMapping("/{id}/ai/summary") public ApiResponse<RecordingView> summarize(HttpServletRequest request,@PathVariable String id,@RequestBody(required=false) Task task) {
    String type=task!=null && ("points".equals(task.type())||"outline".equals(task.type()))?task.type():"summary";
    return ApiResponse.ok(recordings.start(current.require(request),id,type,task));
  }
  @PostMapping("/{id}/note") public ApiResponse<String> note(HttpServletRequest request,@PathVariable String id) {
    return ApiResponse.ok(recordings.note(current.require(request),id));
  }
  @PostMapping("/{id}/knowledge/{baseId}") public ApiResponse<String> knowledge(HttpServletRequest request,@PathVariable String id,@PathVariable String baseId) {
    return ApiResponse.ok(recordings.knowledge(current.require(request),id,baseId));
  }
  @PostMapping("/{id}/export") public ResponseEntity<byte[]> export(HttpServletRequest request,@PathVariable String id,@RequestBody Export body) {
    String format=Objects.toString(body.format(),"markdown");
    String text=recordings.export(current.require(request),id,format);
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM).header(HttpHeaders.CONTENT_DISPOSITION,
        "attachment; filename=recording."+(format.equals("markdown")?"md":format)).body(text.getBytes(StandardCharsets.UTF_8));
  }
}
