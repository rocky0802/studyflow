package com.studyflow.weather;

import java.net.URI;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Backend-only configuration for the weather integration. Never expose credentials to the frontend. */
@Component
@ConfigurationProperties(prefix = "studyflow.weather")
public class WeatherProperties {
  private boolean enabled = true;
  private String provider = "open-meteo";
  private String geocodingBaseUrl = "";
  private String forecastBaseUrl = "";
  private String reverseBaseUrl = "";
  private int timeoutMs = 3000;
  private int cacheTtlMinutes = 20;
  private int rateLimitPerMinute = 30;

  public boolean configured() {
    return enabled
        && "open-meteo".equalsIgnoreCase(provider == null ? "" : provider.trim())
        && validBase(geocodingBaseUrl)
        && validBase(forecastBaseUrl)
        && validBase(reverseBaseUrl)
        && timeoutMs > 0
        && cacheTtlMinutes > 0;
  }

  static boolean validBase(String value) {
    if (value == null || value.isBlank()) return false;
    try {
      URI uri = URI.create(value.trim());
      String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
      return ("http".equals(scheme) || "https".equals(scheme)) && uri.getHost() != null && !uri.getHost().isBlank();
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  public boolean isEnabled() { return enabled; }
  public void setEnabled(boolean enabled) { this.enabled = enabled; }
  public String getProvider() { return provider; }
  public void setProvider(String provider) { this.provider = provider; }
  public String getGeocodingBaseUrl() { return geocodingBaseUrl; }
  public void setGeocodingBaseUrl(String geocodingBaseUrl) { this.geocodingBaseUrl = geocodingBaseUrl; }
  public String getForecastBaseUrl() { return forecastBaseUrl; }
  public void setForecastBaseUrl(String forecastBaseUrl) { this.forecastBaseUrl = forecastBaseUrl; }
  public String getReverseBaseUrl() { return reverseBaseUrl; }
  public void setReverseBaseUrl(String reverseBaseUrl) { this.reverseBaseUrl = reverseBaseUrl; }
  public int getTimeoutMs() { return timeoutMs; }
  public void setTimeoutMs(int timeoutMs) { this.timeoutMs = timeoutMs; }
  public int getCacheTtlMinutes() { return cacheTtlMinutes; }
  public void setCacheTtlMinutes(int cacheTtlMinutes) { this.cacheTtlMinutes = cacheTtlMinutes; }
  public int getRateLimitPerMinute() { return rateLimitPerMinute; }
  public void setRateLimitPerMinute(int rateLimitPerMinute) { this.rateLimitPerMinute = rateLimitPerMinute; }
}
