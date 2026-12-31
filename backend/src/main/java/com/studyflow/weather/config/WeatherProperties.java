package com.studyflow.weather.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "studyflow.weather")
public record WeatherProperties(
    @DefaultValue("https://api.open-meteo.com") String forecastBaseUrl,
    @DefaultValue("https://geocoding-api.open-meteo.com") String geocodingBaseUrl,
    @DefaultValue("3s") Duration connectTimeout,
    @DefaultValue("6s") Duration readTimeout,
    @DefaultValue("60") int requestsPerMinute,
    @DefaultValue("20") int cacheMinutes,
    @DefaultValue("30") int rateLimitRetryAfterSeconds) {
}
