package com.studyflow.weather;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Current weather for the welcome page. Real observations come from the configured upstream provider;
 * failures are reported through the shared error envelope and the frontend hides the weather block.
 */
@RestController
@RequestMapping("/api/weather")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class WeatherController {
  private final CurrentUser current;
  private final WeatherService weather;

  public WeatherController(CurrentUser current, WeatherService weather) {
    this.current = current;
    this.weather = weather;
  }

  @GetMapping("/current")
  public ApiResponse<WeatherView> current(HttpServletRequest request,
      @RequestParam(required = false) String city,
      @RequestParam(required = false) String unit,
      @RequestParam(required = false) String latitude,
      @RequestParam(required = false) String longitude) {
    long userId = current.require(request);
    return ApiResponse.ok(weather.current(userId, city, unit, latitude, longitude));
  }
}
