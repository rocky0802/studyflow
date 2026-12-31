package com.studyflow.notification.controller;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.notification.dto.NotificationRequests.*;
import com.studyflow.notification.service.PreferenceService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class PreferenceController {
  private final CurrentUser users;
  private final PreferenceService preferences;
  public PreferenceController(CurrentUser users,PreferenceService preferences) { this.users=users;this.preferences=preferences; }
  @GetMapping("/notification-preferences") public Object get(HttpServletRequest r) { return ApiResponse.ok(preferences.get(users.require(r))); }
  @PutMapping("/notification-preferences") public Object save(HttpServletRequest r,@Valid @RequestBody Preferences input) {
    return ApiResponse.ok(preferences.save(users.require(r),input));
  }
  @PatchMapping("/notification-preferences/{section:channels|events|quiet-hours}") public Object patch(HttpServletRequest r,@Valid @RequestBody Preferences input) {
    return save(r,input);
  }
  @PostMapping("/notification-preferences/reset") public Object reset(HttpServletRequest r) { return ApiResponse.ok(preferences.save(users.require(r),null)); }
  @GetMapping("/notification-channels/status") public Object channels(HttpServletRequest r) { return ApiResponse.ok(preferences.channels(users.require(r))); }
  @GetMapping("/notification-channels/test/{id}") public Object state(HttpServletRequest r,@PathVariable String id) {
    return ApiResponse.ok(preferences.testState(users.require(r),id));
  }
  @PostMapping("/notification-channels/test") public Object test(HttpServletRequest r,@Valid @RequestBody Test input) {
    return ApiResponse.ok(preferences.test(users.require(r),input.channel()));
  }
}
