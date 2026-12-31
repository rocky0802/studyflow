package com.studyflow.bot;

import com.studyflow.bot.BotDtos.*;
import com.studyflow.bot.service.BotHistoryService;
import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/bots")
@CrossOrigin(origins="${studyflow.frontend-url}")
public class BotController {
  private final CurrentUser current; private final BotService bots;
  private final BotHistoryService history;
  public BotController(CurrentUser current,BotService bots,BotHistoryService history){this.current=current;this.bots=bots;this.history=history;}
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
  @PostMapping("/test-connection") public ApiResponse<ConnectionTestResult> testCredentials(@RequestBody ConnectionTest body){return ApiResponse.ok(bots.testCredentials(body));}
  @GetMapping("/statistics") public ApiResponse<Statistics> statistics(HttpServletRequest r){return ApiResponse.ok(history.statistics(current.require(r)));}
  @GetMapping("/{id}/statistics") public ApiResponse<BotStatistics> oneStatistics(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(history.statistics(current.require(r),id));}

  @GetMapping("/messages/page")
  public ApiResponse<HistoryPage<?>> messagePage(HttpServletRequest r, @Valid @ModelAttribute Filter filter,
      @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
    return ApiResponse.ok(history.page(current.require(r),History.messages,filter,page,pageSize));
  }
  @GetMapping("/logs/page")
  public ApiResponse<HistoryPage<?>> logPage(HttpServletRequest r, @Valid @ModelAttribute Filter filter,
      @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
    return ApiResponse.ok(history.page(current.require(r),History.logs,filter,page,pageSize));
  }
  @GetMapping({"/messages","/{id}/messages"})
  public ApiResponse<?> messages(HttpServletRequest r,@PathVariable(required=false) String id) {
    return ApiResponse.ok(history.page(current.require(r),History.messages,Filter.bot(id),1,500).items());
  }
  @GetMapping({"/logs","/{id}/logs"})
  public ApiResponse<?> logs(HttpServletRequest r,@PathVariable(required=false) String id) {
    return ApiResponse.ok(history.page(current.require(r),History.logs,Filter.bot(id),1,500).items());
  }
  @GetMapping("/messages/{id}")
  public ApiResponse<MessageView> detail(HttpServletRequest r,@PathVariable String id) {
    return ApiResponse.ok(history.detail(current.require(r),id));
  }
  @DeleteMapping("/{kind:messages|logs}/{id}")
  public ApiResponse<Deleted> deleteRecord(HttpServletRequest r,@PathVariable History kind,@PathVariable String id) {
    return ApiResponse.ok(history.delete(current.require(r),kind,List.of(id)));
  }
  @PostMapping("/{kind:messages|logs}/batch-delete")
  public ApiResponse<Deleted> deleteRecords(HttpServletRequest r,@PathVariable History kind,@Valid @RequestBody BatchDelete body) {
    return ApiResponse.ok(history.delete(current.require(r),kind,body.ids()));
  }
  @PostMapping("/{kind:messages|logs}/clear")
  public ApiResponse<Deleted> clear(HttpServletRequest r,@PathVariable History kind,@Valid @RequestBody Clear body) {
    return ApiResponse.ok(history.clear(current.require(r),kind,body));
  }
  @GetMapping("/{id}/capabilities") public ApiResponse<List<Capability>> capabilities(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.capabilities(current.require(r),id));}
  @PutMapping("/{id}/capabilities") public ApiResponse<List<Capability>> saveCapabilities(HttpServletRequest r,@PathVariable String id,@RequestBody List<Capability> body){bots.saveCapabilities(current.require(r),id,body);return ApiResponse.ok(bots.capabilities(current.require(r),id));}
  @GetMapping("/{id}/config") public ApiResponse<Config> config(HttpServletRequest r,@PathVariable String id){return ApiResponse.ok(bots.config(current.require(r),id));}
  @PutMapping("/{id}/config") public ApiResponse<Void> saveConfig(HttpServletRequest r,@PathVariable String id,@RequestBody Config body){bots.saveConfig(current.require(r),id,body);return ApiResponse.ok(null);}
}
