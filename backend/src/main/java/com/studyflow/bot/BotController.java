package com.studyflow.bot;

import com.studyflow.bot.BotDtos.*;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/bots")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class BotController {
  private final CurrentUser current; private final BotService bots;
  public BotController(CurrentUser current,BotService bots){this.current=current;this.bots=bots;}
  @GetMapping public ApiResponse<List<BotView>> list(HttpServletRequest r){return ApiResponse.ok(bots.list(current.require(r)));}
  @PostMapping public ApiResponse<BotView> create(HttpServletRequest r,@Valid @RequestBody Create body){return ApiResponse.ok(bots.create(current.require(r),body));}
  @GetMapping("/{id}") public ApiResponse<BotView> get(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.get(current.require(r),id));}
  @PatchMapping("/{id}") public ApiResponse<BotView> update(HttpServletRequest r,@PathVariable String id,@Valid @RequestBody Patch body){return ApiResponse.ok(bots.update(current.require(r),id,body));}
  @DeleteMapping("/{id}") public ApiResponse<Void> delete(HttpServletRequest r,@PathVariable String id){bots.remove(current.require(r),id);return ApiResponse.ok(null);}
  @PostMapping("/{id}/start") public ApiResponse<Status> start(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.start(current.require(r),id));}
  @PostMapping("/{id}/stop") public ApiResponse<Status> stop(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.stop(current.require(r),id));}
  @PostMapping("/{id}/restart") public ApiResponse<Status> restart(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.restart(current.require(r),id));}
  @GetMapping("/{id}/status") public ApiResponse<Status> status(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.status(current.require(r),id));}
  @PostMapping("/{id}/test-connection") public ApiResponse<Status> test(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.test(current.require(r),id));}
  @GetMapping("/statistics") public ApiResponse<Statistics> statistics(HttpServletRequest r){return ApiResponse.ok(bots.statistics(current.require(r)));}
  @GetMapping("/{id}/statistics") public ApiResponse<BotStatistics> oneStatistics(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.statistics(current.require(r),id));}
  @GetMapping("/messages") public ApiResponse<List<MessageView>> allMessages(HttpServletRequest r){return ApiResponse.ok(bots.messages(current.require(r)));}
  @GetMapping("/{id}/messages") public ApiResponse<List<MessageView>> messages(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.messages(current.require(r),id));}
  @GetMapping("/logs") public ApiResponse<List<LogView>> allLogs(HttpServletRequest r){return ApiResponse.ok(bots.logs(current.require(r)));}
  @GetMapping("/{id}/logs") public ApiResponse<List<LogView>> logs(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.logs(current.require(r),id));}
  @GetMapping("/{id}/capabilities") public ApiResponse<List<Capability>> capabilities(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.capabilities(current.require(r),id));}
  @PutMapping("/{id}/capabilities") public ApiResponse<List<Capability>> saveCapabilities(HttpServletRequest r,@PathVariable String id,@RequestBody List<Capability> body){bots.saveCapabilities(current.require(r),id,body);return ApiResponse.ok(bots.capabilities(current.require(r),id));}
  @GetMapping("/{id}/config") public ApiResponse<Config> config(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.config(current.require(r),id));}
  @PutMapping("/{id}/config") public ApiResponse<Void> saveConfig(HttpServletRequest r,@PathVariable String id,@RequestBody Config body){bots.saveConfig(current.require(r),id,body);return ApiResponse.ok(null);}
}
