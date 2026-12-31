package com.studyflow.bot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class QqOfficialBotServiceTest {
  private final ObjectMapper json = new ObjectMapper();

  @Test void onlyAnUnambiguousReceiptIsAccepted() throws Exception {
    QqOfficialBotService.requireAccepted(200,json.readTree("{\"id\":\"m1\"}"),true);
    QqOfficialBotService.requireAccepted(201,json.readTree("{\"id\":\"m2\",\"code\":0,\"err_code\":\"0\"}"),false);
    for(String body:List.of("null","{}","{\"id\":true}","{\"id\":\" \"}","{\"id\":\"m\",\"code\":false}")) {
      var result=json.readTree(body);
      assertEquals("BOT_SEND_UNCONFIRMED",assertThrows(ApiException.class,
          ()->QqOfficialBotService.requireAccepted(200,result,true)).code());
    }
    var rejected=json.readTree("{\"id\":\"m\",\"code\":0,\"err_code\":27,\"message\":\"private-content\"}");
    var error=assertThrows(ApiException.class,()->QqOfficialBotService.requireAccepted(200,rejected,true));
    assertEquals("QQ_API_27",error.code());
    assertFalse(error.getMessage().contains("private-content"));
    var body=json.readTree("{\"id\":\"m\"}");
    assertEquals("BOT_SEND_FAILED",assertThrows(ApiException.class,()->QqOfficialBotService.requireAccepted(502,body,true)).code());
    assertEquals("BOT_RATE_LIMITED",assertThrows(ApiException.class,()->QqOfficialBotService.requireAccepted(429,null,true)).code());
    assertTrue(assertThrows(ApiException.class,()->QqOfficialBotService.requireAccepted(403,null,true)).getMessage().contains("主动"));
    assertTrue(assertThrows(ApiException.class,()->QqOfficialBotService.requireAccepted(403,null,false)).getMessage().contains("回复"));
  }

  @Test void handlesBothRetryAfterFormatsAndMissingHeaders() {
    Instant now=Instant.parse("2026-12-27T10:00:00Z");
    assertEquals(now.plusSeconds(20),QqOfficialBotService.retryAfter("20",now));
    assertEquals(now.plusSeconds(90),QqOfficialBotService.retryAfter("Sun, 27 Dec 2026 10:01:30 GMT",now));
    assertEquals(now.plusSeconds(60),QqOfficialBotService.retryAfter("invalid",now));
  }
}
