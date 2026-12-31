package com.studyflow.agent;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat/agent")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class AgentController {
  private final CurrentUser users;
  private final AgentStore store;
  private final AgentSettings settings;
  private final AgentMailPolicy mail;
  public AgentController(CurrentUser users,AgentStore store,AgentSettings settings,AgentMailPolicy mail){this.users=users;this.store=store;this.settings=settings;this.mail=mail;}
  @GetMapping("/mail-grant") public Object grant(HttpServletRequest r){return ApiResponse.ok(mail.view(users.require(r)));}
  @PutMapping("/mail-grant") public Object authorize(HttpServletRequest r,@Valid @RequestBody AgentMailPolicy.Input input){return ApiResponse.ok(mail.save(users.require(r),input));}
  @DeleteMapping("/mail-grant") public Object revoke(HttpServletRequest r){return ApiResponse.ok(mail.revoke(users.require(r)));}
  @GetMapping("/probes") public Object probes(HttpServletRequest r){return ApiResponse.ok(settings.statuses(users.require(r)));}
  @PostMapping("/probes/{model}") public Object probe(HttpServletRequest r,@PathVariable String model){return ApiResponse.ok(settings.test(users.require(r),model));}
  public record Decision(@NotNull Boolean approve) {}
  @GetMapping("/{conversation}/steps") public Object steps(HttpServletRequest request,@PathVariable String conversation){
    return ApiResponse.ok(store.history(users.require(request),conversation));
  }
  @PostMapping("/{task}/confirm/{id}") public Object decide(HttpServletRequest request,@PathVariable String task,@PathVariable String id,@RequestBody @Valid Decision body){
    store.decide(users.require(request),task,id,body.approve());return ApiResponse.ok(true);
  }
}
