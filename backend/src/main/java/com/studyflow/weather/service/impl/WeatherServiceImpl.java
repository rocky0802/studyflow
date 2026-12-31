package com.studyflow.weather.service.impl;

import com.studyflow.common.ApiException;
import com.studyflow.location.service.LocationService;
import com.studyflow.location.vo.LocationVO;
import com.studyflow.weather.client.OpenMeteoClient;
import com.studyflow.weather.service.WeatherService;
import com.studyflow.weather.vo.CurrentWeatherVO;
import org.springframework.stereotype.Service;

@Service
public class WeatherServiceImpl implements WeatherService {
  private final LocationService locations;
  private final OpenMeteoClient client;

  public WeatherServiceImpl(LocationService locations, OpenMeteoClient client) {
    this.locations = locations;
    this.client = client;
  }

  @Override
  public CurrentWeatherVO current(long userId, String unit) {
    LocationVO location = locations.current(userId)
        .orElseThrow(() -> ApiException.invalid("请先选择城市"));
    return client.current(location, unit);
  }
}
