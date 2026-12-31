package com.studyflow.learning;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class LearningSettingsController {
  public record Toggle(@NotNull Boolean enabled, @NotNull @PositiveOrZero Long version) {}
  public record Edit(@NotNull @Size(max=8000) String summary, @NotNull @PositiveOrZero Long version) {}
  private final CurrentUser users;
  private final LearningPreferences preferences;
  private final LearningMemory memory;
  private final KnowledgePoints points;

  public LearningSettingsController(CurrentUser users,LearningPreferences preferences,LearningMemory memory,KnowledgePoints points) {
    this.users=users;this.preferences=preferences;this.memory=memory;this.points=points;
  }
  @GetMapping("/learning") public Object get(HttpServletRequest r) {
    return ApiResponse.ok(preferences.get(users.require(r)));
  }
  @PutMapping("/learning") public Object save(HttpServletRequest r,@Valid @RequestBody LearningPreferences.Settings input) {
    return ApiResponse.ok(preferences.save(users.require(r),input));
  }
  @PostMapping("/learning/reset") public Object reset(HttpServletRequest r,@RequestParam long revision) {
    return ApiResponse.ok(preferences.reset(users.require(r),revision));
  }
  @GetMapping("/memory") public Object read(HttpServletRequest r) {
    return ApiResponse.ok(memory.read(users.require(r)));
  }
  @PutMapping("/memory/enabled") public Object enable(HttpServletRequest r,@Valid @RequestBody Toggle input) {
    return ApiResponse.ok(memory.toggle(users.require(r),input.enabled(),input.version()));
  }
  @PutMapping("/memory/summary") public Object edit(HttpServletRequest r,@Valid @RequestBody Edit input) {
    return ApiResponse.ok(memory.edit(users.require(r),input.summary(),input.version()));
  }
  @PostMapping("/memory/refresh") public Object refresh(HttpServletRequest r,@RequestParam long version) {
    return ApiResponse.ok(memory.refresh(users.require(r),version));
  }
  @DeleteMapping("/memory") public Object clear(HttpServletRequest r,@RequestParam long version) {
    return ApiResponse.ok(memory.clear(users.require(r),version));
  }
  @GetMapping("/learning/points/{kind}/{id}") public Object points(HttpServletRequest r,@PathVariable String kind,@PathVariable String id) {
    return ApiResponse.ok(points.read(users.require(r),kind,id));
  }
  @PostMapping("/learning/points/{kind}/{id}") public Object generate(HttpServletRequest r,@PathVariable String kind,@PathVariable String id) {
    return ApiResponse.ok(points.request(users.require(r),kind,id));
  }
}
