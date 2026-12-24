package com.studyflow.bot;

import com.fasterxml.jackson.databind.JsonNode;
import com.studyflow.bot.BotDtos.WebhookResult;
import com.studyflow.common.ApiResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bots/{id}/webhook")
public class BotWebhookController {
  private final BotService bots;
  public BotWebhookController(BotService bots) { this.bots = bots; }

  @PostMapping("/onebot")
  public ApiResponse<WebhookResult> oneBot(@PathVariable String id,
      @RequestHeader(value = "Authorization", required = false) String authorization,
      @RequestBody JsonNode event) {
    return ApiResponse.ok(bots.handleOneBotEvent(id, authorization, event));
  }
}
