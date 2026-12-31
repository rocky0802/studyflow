package com.studyflow.weather;

import com.studyflow.common.ApiResponse;
import com.studyflow.common.security.CurrentUser;
import com.studyflow.weather.service.WeatherService;
import com.studyflow.weather.vo.CurrentWeatherVO;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/weather")
@CrossOrigin(origins = "${studyflow.frontend-url}")
public class WeatherController {
  private final WeatherService weather;
  private final CurrentUser current;

  public WeatherController(WeatherService weather, CurrentUser current) {
    this.weather = weather;
    this.current = current;
  }

  @GetMapping("/current")
  public ApiResponse<CurrentWeatherVO> current(HttpServletRequest request,
      @RequestParam(defaultValue = "celsius") String unit) {
    return ApiResponse.ok(weather.current(current.require(request), unit));
  }
}
