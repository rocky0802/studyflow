package com.studyflow.model.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.service.ModelService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai/models")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class ModelController {
  private final ModelService service;private final CurrentUser users;
  public ModelController(ModelService service,CurrentUser users) { this.service=service;this.users=users; }
  @GetMapping public Object list(HttpServletRequest r) { return ApiResponse.ok(service.models(users.require(r))); }
  @PostMapping public Object create(HttpServletRequest r,@Valid @RequestBody ModelRequest b) { return ApiResponse.ok(service.saveModel(users.require(r),null,b)); }
  @PutMapping("/{id}") public Object update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody ModelRequest b) { return ApiResponse.ok(service.saveModel(users.require(r),id,b)); }
  @DeleteMapping("/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.deleteModel(users.require(r),id);return ApiResponse.ok(null); }
  @PostMapping("/import") public Object importModels(HttpServletRequest r,@Valid @RequestBody ImportRequest b) { return ApiResponse.ok(service.importModels(users.require(r),b)); }
  @GetMapping("/available") public Object available(HttpServletRequest r) { return ApiResponse.ok(service.availableModels(users.require(r))); }
  @PutMapping("/default") public Object setDefault(HttpServletRequest r,@Valid @RequestBody DefaultRequest b) { service.setDefault(users.require(r),b.modelConfigId());return ApiResponse.ok(null); }
  @PostMapping("/{id}/test") public Object test(HttpServletRequest r,@PathVariable String id) { long u=users.require(r);var model=service.models(u).stream().filter(m->m.config().id().equals(id)).findFirst().orElseThrow(com.studyflow.common.ApiException::missing);return ApiResponse.ok(service.test(u,model.config().providerId(),id)); }
  @PostMapping("/batch-test") public Object batch(HttpServletRequest r,@Valid @RequestBody IdsRequest b) { return ApiResponse.ok(service.batchTest(users.require(r),b.ids())); }
}
