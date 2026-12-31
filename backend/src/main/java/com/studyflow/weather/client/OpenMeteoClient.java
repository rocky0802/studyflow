package com.studyflow.weather.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.common.ratelimit.MinuteRateLimiter;
import com.studyflow.location.vo.LocationVO;
import com.studyflow.weather.config.WeatherProperties;
import com.studyflow.weather.vo.CurrentWeatherVO;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;

@Component
public class OpenMeteoClient {
  private final WeatherProperties properties;
  private final ObjectMapper json;
  private final CloseableHttpClient http;
  private final MinuteRateLimiter limiter;
  private final Map<City, CachedValue<Place>> placeCache = new ConcurrentHashMap<>();
  private final Map<WeatherKey, CachedValue<CurrentWeatherVO>> weatherCache = new ConcurrentHashMap<>();

  public OpenMeteoClient(WeatherProperties properties, ObjectMapper json) {
    this.properties = properties;
    this.json = json;
    this.limiter = new MinuteRateLimiter(properties.requestsPerMinute());
    Duration connect = timeout(properties.connectTimeout());
    Duration read = timeout(properties.readTimeout());
    this.http = HttpClients.custom()
        .setConnectionManager(PoolingHttpClientConnectionManagerBuilder.create()
            .setDefaultConnectionConfig(ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connect.toMillis()))
                .setSocketTimeout(Timeout.ofMilliseconds(read.toMillis()))
                .build())
            .build())
        .disableRedirectHandling()
        .disableAutomaticRetries()
        .setDefaultRequestConfig(RequestConfig.custom()
            .setConnectionRequestTimeout(Timeout.ofMilliseconds(connect.toMillis()))
            .setResponseTimeout(Timeout.ofMilliseconds(read.toMillis()))
            .build())
        .build();
  }

  public CurrentWeatherVO current(LocationVO location, String unit) {
    String normalizedUnit = normalizeUnit(unit);
    String cityName = location.city() == null ? "" : location.city().strip();
    if (cityName.isEmpty()) throw ApiException.invalid("请先选择城市");
    City city = new City(cityName, location.countryCode(), location.province(), location.cityCode());
    WeatherKey cacheKey = new WeatherKey(city, normalizedUnit);
    CachedValue<CurrentWeatherVO> cached = weatherCache.get(cacheKey);
    long now = System.currentTimeMillis();
    if (cached != null && cached.expiresAt() > now) return cached.value();

    Place place = findPlace(city);
    Map<String, String> params = new LinkedHashMap<>();
    params.put("latitude", decimal(place.latitude()));
    params.put("longitude", decimal(place.longitude()));
    params.put("current", "temperature_2m,weather_code,is_day");
    params.put("daily", "temperature_2m_max,temperature_2m_min");
    params.put("timezone", "auto");
    params.put("timeformat", "unixtime");
    params.put("forecast_days", "1");
    JsonNode response = requestJson(URI.create(base(properties.forecastBaseUrl()) + "/v1/forecast?" + query(params)));
    JsonNode current = response.path("current");
    JsonNode daily = response.path("daily");
    double temperature = requiredNumber(current, "temperature_2m");
    double maximum = requiredNumber(daily.path("temperature_2m_max"), 0);
    double minimum = requiredNumber(daily.path("temperature_2m_min"), 0);
    if (isFahrenheit(normalizedUnit)) {
      temperature = toFahrenheit(temperature);
      maximum = toFahrenheit(maximum);
      minimum = toFahrenheit(minimum);
    }
    if (!current.path("weather_code").isIntegralNumber() || !current.path("time").isIntegralNumber()) throw unavailable();
    int code = current.path("weather_code").asInt();
    int day = current.path("is_day").asInt(-1);
    long observed = current.path("time").asLong();
    Instant updatedAt = Instant.now();
    if ((day != 0 && day != 1) || observed < updatedAt.getEpochSecond() - 3600
        || observed > updatedAt.getEpochSecond() + 300 || minimum > maximum) throw unavailable();
    CurrentWeatherVO weather = new CurrentWeatherVO(
        cityName, temperature, condition(code), description(code), day == 1,
        Instant.ofEpochSecond(observed), maximum, minimum, normalizedUnit, updatedAt);
    if (weatherCache.size() > 512) weatherCache.clear();
    weatherCache.put(cacheKey, new CachedValue<>(weather,
        now + Math.max(1, properties.cacheMinutes()) * 60_000L));
    return weather;
  }

  private Place findPlace(City key) {
    long now = System.currentTimeMillis();
    CachedValue<Place> cached = placeCache.get(key);
    if (cached != null && cached.expiresAt() > now) return cached.value();
    Map<String, String> params = new LinkedHashMap<>();
    String name = key.name().replaceFirst("(?<=\\p{IsHan})市$", "");
    if (name.length() < 2) name = key.name();
    params.put("name", name);
    if (key.country() != null) params.put("countryCode", key.country());
    params.put("count", "10");
    params.put("language", "zh");
    params.put("format", "json");
    JsonNode response = requestJson(URI.create(base(properties.geocodingBaseUrl()) + "/v1/search?" + query(params)));
    JsonNode result = null;
    for (JsonNode candidate : response.path("results")) {
      if (!candidate.path("latitude").isNumber() || !candidate.path("longitude").isNumber()
          || Math.abs(candidate.path("latitude").asDouble()) > 90 || Math.abs(candidate.path("longitude").asDouble()) > 180) continue;
      if (key.country() != null && !key.country().equalsIgnoreCase(candidate.path("country_code").asText())) continue;
      String feature = candidate.path("feature_code").asText("");
      if (!feature.startsWith("PPL") && !feature.startsWith("PCL")) continue;
      String region = candidate.path("admin1").asText("");
      if (key.province() != null && !region.isBlank() && (key.province().startsWith(region) || region.startsWith(key.province()))) {
        result = candidate;
        break;
      }
      if (result == null) result = candidate;
    }
    if (result == null) {
      throw new ApiException(404, "CITY_NOT_FOUND", "未找到该城市，请检查城市名称");
    }
    Place place = new Place(result.path("latitude").asDouble(), result.path("longitude").asDouble());
    if (placeCache.size() > 512) placeCache.clear();
    placeCache.put(key, new CachedValue<>(place, now + Math.max(1, properties.cacheMinutes()) * 60_000L));
    return place;
  }

  private JsonNode requestJson(URI uri) {
    if (!limiter.tryAcquire(System.currentTimeMillis())) {
      throw new ApiException(429, "WEATHER_RATE_LIMITED",
          "天气服务请求过于频繁，请 " + Math.max(1, properties.rateLimitRetryAfterSeconds()) + " 秒后重试");
    }
    HttpGet request = new HttpGet(uri);
    request.setHeader("Accept", "application/json");
    try {
      return http.execute(request, response -> {
        if (response.getCode() == 429) {
          throw new ApiException(429, "WEATHER_RATE_LIMITED", "天气服务请求过于频繁，请稍后重试");
        }
        if (response.getCode() < 200 || response.getCode() >= 300) throw unavailable();
        HttpEntity entity = response.getEntity();
        if (entity == null) throw unavailable();
        JsonNode body = json.readTree(EntityUtils.toString(entity, StandardCharsets.UTF_8));
        if (body == null || !body.isObject()) throw unavailable();
        return body;
      });
    } catch (SocketTimeoutException e) {
      throw new ApiException(504, "WEATHER_TIMEOUT", "天气服务请求超时",e);
    } catch (IOException e) {
      if (isTimeout(e)) throw new ApiException(504, "WEATHER_TIMEOUT", "天气服务请求超时",e);
      throw new ApiException(503,"WEATHER_UNAVAILABLE","天气暂不可用",e);
    }
  }

  @PreDestroy
  public void close() {
    try {
      http.close();
    } catch (IOException ignored) {
      // The client is being discarded during application shutdown.
    }
  }

  private static String condition(int code) {
    if (code == 0) return "clear";
    if (code == 1 || code == 2) return "partly-cloudy";
    if (code == 3 || code == 45 || code == 48) return "cloudy";
    if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "rain";
    if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "snow";
    if (code >= 95 && code <= 99) return "rain";
    throw unavailable();
  }

  private static String description(int code) {
    if (code == 0) return "晴";
    if (code == 1) return "大部晴朗";
    if (code == 2) return "多云";
    if (code == 3) return "阴";
    if (code == 45 || code == 48) return "雾";
    if (code >= 51 && code <= 57) return "毛毛雨";
    if (code >= 61 && code <= 67) return "雨";
    if (code >= 71 && code <= 77) return "雪";
    if (code >= 80 && code <= 82) return "阵雨";
    if (code == 85 || code == 86) return "阵雪";
    if (code >= 95 && code <= 99) return "雷雨";
    throw unavailable();
  }

  private static double requiredNumber(JsonNode node, String field) {
    if (!node.path(field).isNumber()) throw unavailable();
    return node.path(field).asDouble();
  }

  private static double requiredNumber(JsonNode array, int index) {
    if (!array.isArray() || index >= array.size() || !array.path(index).isNumber()) throw unavailable();
    return array.path(index).asDouble();
  }

  private static String normalizeUnit(String unit) {
    if (unit == null || unit.isBlank() || "celsius".equalsIgnoreCase(unit)) return "celsius";
    if ("fahrenheit".equalsIgnoreCase(unit)) return "fahrenheit";
    throw ApiException.invalid("温度单位无效");
  }

  private static boolean isFahrenheit(String unit) {
    return "fahrenheit".equals(unit);
  }

  private static double toFahrenheit(double celsius) {
    return Math.round((celsius * 9.0 / 5.0 + 32.0) * 10.0) / 10.0;
  }

  private static String decimal(double value) {
    return String.format(Locale.ROOT, "%.4f", value);
  }

  private static String base(String value) {
    return value == null ? "" : value.replaceAll("/+$", "");
  }

  private static Duration timeout(Duration value) {
    return value == null || value.isNegative() || value.isZero() ? Duration.ofSeconds(3) : value;
  }

  private static boolean isTimeout(Throwable error) {
    Throwable current = error;
    while (current != null) {
      if (current instanceof SocketTimeoutException) return true;
      current = current.getCause();
    }
    return false;
  }

  private static String query(Map<String, String> values) {
    return values.entrySet().stream()
        .map(entry -> encode(entry.getKey()) + "=" + encode(entry.getValue()))
        .reduce((left, right) -> left + "&" + right)
        .orElse("");
  }

  private static String encode(String value) {
    return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
  }

  private static ApiException unavailable() {
    return new ApiException(503, "WEATHER_UNAVAILABLE", "天气暂不可用");
  }

  private record City(String name, String country, String province, String code) {}
  private record WeatherKey(City city, String unit) {}
  private record Place(double latitude, double longitude) {}

  private record CachedValue<T>(T value, long expiresAt) {
  }
}
