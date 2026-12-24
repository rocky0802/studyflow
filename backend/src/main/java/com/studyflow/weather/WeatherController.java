package com.studyflow.weather;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Reserved integration point. Never presents demo weather as live observations. */
@RestController
@RequestMapping("/api/weather")
@CrossOrigin(originPatterns = {"http://localhost:[*]", "http://127.0.0.1:[*]", "https://*.xmyy.ccwu.cc"})
public class WeatherController {
  @GetMapping("/current")
  public ResponseEntity<Map<String, Object>> current() {
    return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
        "success", false,
        "code", "WEATHER_NOT_CONFIGURED",
        "message", "天气服务暂未配置"));
  }
}
