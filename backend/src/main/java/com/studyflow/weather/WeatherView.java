package com.studyflow.weather;

/** Current weather returned by GET /api/weather/current. */
public record WeatherView(
    String city,
    double temperature,
    String condition,
    String description,
    boolean isDay,
    String observedAt,
    boolean demo) {
}
