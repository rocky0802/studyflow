package com.studyflow.model.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.service.ModelService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai/providers")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class ProviderController {
  private final ModelService service;private final CurrentUser users;
  public ProviderController(ModelService service,CurrentUser users) { this.service=service;this.users=users; }
  @GetMapping public Object list(HttpServletRequest r) { return ApiResponse.ok(service.providers(users.require(r))); }
  @PostMapping public Object create(HttpServletRequest r,@Valid @RequestBody ProviderRequest body) { return ApiResponse.ok(service.saveProvider(users.require(r),null,body)); }
  @PutMapping("/{id}") public Object update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody ProviderRequest body) { return ApiResponse.ok(service.saveProvider(users.require(r),id,body)); }
  @PatchMapping("/{id}/status") public Object status(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody StatusRequest body) { return ApiResponse.ok(service.status(users.require(r),id,body.enabled())); }
  @DeleteMapping("/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.deleteProvider(users.require(r),id);return ApiResponse.ok(null); }
  @PostMapping("/{id}/test") public Object test(HttpServletRequest r,@PathVariable String id) { return ApiResponse.ok(service.test(users.require(r),id,null)); }
  @GetMapping("/{id}/remote-models") public Object remote(HttpServletRequest r,@PathVariable String id,@RequestParam(required=false) String keyword) { return ApiResponse.ok(service.remote(users.require(r),id,keyword)); }
}
