package com.studyflow.weather.service;

import com.studyflow.weather.vo.CurrentWeatherVO;

public interface WeatherService {
  CurrentWeatherVO current(long userId, String unit);
}
