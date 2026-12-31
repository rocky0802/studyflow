package com.studyflow.bot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;

@RestController
@RequestMapping("/api/qq-bot/callback")
public class QqOfficialCallbackController {
  private final BotService bots; private final ObjectMapper json;
  public QqOfficialCallbackController(BotService bots, ObjectMapper json) { this.bots = bots; this.json = json; }

  @PostMapping("/{callbackKey}")
  public ApiResponse<JsonNode> callback(@PathVariable String callbackKey, HttpServletRequest request) throws Exception {
    String raw = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    return ApiResponse.ok(bots.handleOfficialCallback(callbackKey, request.getHeader("X-Signature-Timestamp"), request.getHeader("X-Signature-Ed25519"), raw));
  }
}
