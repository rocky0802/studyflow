package com.studyflow.location.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "studyflow.location.geocoding")
public record GeocodingProperties(
    @DefaultValue("amap") String provider,
    @DefaultValue("") String amapKey,
    @DefaultValue("https://restapi.amap.com") String amapBaseUrl,
    @DefaultValue("") String mapboxToken,
    @DefaultValue("https://api.mapbox.com") String mapboxBaseUrl,
    @DefaultValue("3s") Duration connectTimeout,
    @DefaultValue("6s") Duration readTimeout,
    @DefaultValue("60") int requestsPerMinute,
    @DefaultValue("30") int cacheMinutes,
    @DefaultValue("30") int rateLimitRetryAfterSeconds) {
  @Override public String toString() { return "GeocodingProperties[provider=" + provider + "]"; }
}
