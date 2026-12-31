package com.studyflow.weather.vo;

import java.time.Instant;

public record CurrentWeatherVO(
    String city,
    double temperature,
    String condition,
    String description,
    boolean isDay,
    Instant observedAt,
    double temperatureMax,
    double temperatureMin,
    String unit,
    Instant updatedAt) {
}
