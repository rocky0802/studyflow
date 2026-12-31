package com.studyflow.chat.controller;

import com.studyflow.chat.service.ChatPreferences;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/settings/chat")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class ChatSettingsController {
  private final CurrentUser users;private final ChatPreferences preferences;
  public ChatSettingsController(CurrentUser users,ChatPreferences preferences){this.users=users;this.preferences=preferences;}
  @GetMapping public Object get(HttpServletRequest request){return ApiResponse.ok(preferences.get(users.require(request)));}
  @PutMapping public Object save(HttpServletRequest request,@Valid @RequestBody ChatPreferences.Settings value){return ApiResponse.ok(preferences.save(users.require(request),value));}
  @PostMapping("/reset") public Object reset(HttpServletRequest request,@RequestParam long revision){return ApiResponse.ok(preferences.reset(users.require(request),revision));}
}
