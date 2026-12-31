package com.studyflow.model.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.model.dto.ModelDtos.*;
import com.studyflow.model.dto.ModelPreferences;
import com.studyflow.model.service.ModelService;
import com.studyflow.model.service.ReasoningProbeService;
import com.studyflow.model.enums.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai/models")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class ModelController {
  private final ModelService service;private final CurrentUser users;
  private final ReasoningProbeService probes;
  public ModelController(ModelService service,CurrentUser users,ReasoningProbeService probes) { this.service=service;this.users=users;this.probes=probes; }
  @PostMapping("/{id}/reasoning-test") public Object startProbe(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(probes.start(users.require(r),id));}
  @GetMapping("/{id}/reasoning-test") public Object probe(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(probes.get(users.require(r),id));}
  @DeleteMapping("/{id}/reasoning-test") public Object cancelProbe(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(probes.cancel(users.require(r),id));}
  @GetMapping public Object list(HttpServletRequest r) { return ApiResponse.ok(service.models(users.require(r))); }
  @GetMapping("/preferences") public Object preferences(HttpServletRequest r){return ApiResponse.ok(service.preferences(users.require(r)));}
  @PutMapping("/preferences") public Object preferences(HttpServletRequest r,@RequestBody ModelPreferences input){return ApiResponse.ok(service.preferences(users.require(r),input));}
  @PostMapping public Object create(HttpServletRequest r,@Valid @RequestBody ModelRequest b) { return ApiResponse.ok(service.saveModel(users.require(r),null,b)); }
  @PutMapping({"/{id}","/{id}/configuration"}) public Object update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody ModelRequest b) { return ApiResponse.ok(service.saveModel(users.require(r),id,b)); }
  @DeleteMapping("/{id}") public Object delete(HttpServletRequest r,@PathVariable String id) { service.deleteModel(users.require(r),id);return ApiResponse.ok(null); }
  @PostMapping("/import") public Object importModels(HttpServletRequest r,@Valid @RequestBody ImportRequest b) { return ApiResponse.ok(service.importModels(users.require(r),b)); }
  @GetMapping("/available") public Object available(HttpServletRequest r,@RequestParam(required=false) ModelCapabilityEnum capability,
      @RequestParam(required=false) ModelProtocolEnum protocol) { return ApiResponse.ok(service.availableModels(users.require(r),capability,protocol)); }
  @PutMapping("/default") public Object setDefault(HttpServletRequest r,@Valid @RequestBody DefaultRequest b) { service.setDefault(users.require(r),b.modelConfigId());return ApiResponse.ok(null); }
  @PostMapping("/{id}/test") public Object test(HttpServletRequest r,@PathVariable String id) { long u=users.require(r);var model=service.models(u).stream().filter(m->m.config().id().equals(id)).findFirst().orElseThrow(com.studyflow.common.ApiException::missing);return ApiResponse.ok(service.test(u,model.config().providerId(),id)); }
  @PostMapping("/batch-test") public Object batch(HttpServletRequest r,@Valid @RequestBody IdsRequest b) { return ApiResponse.ok(service.batchTest(users.require(r),b.ids())); }
}
