package com.studyflow.weather;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Weather integration backed by Open-Meteo geocoding/forecast and BigDataCloud reverse geocoding.
 * Responses are cached in memory by city/unit for a short TTL and concurrent identical misses share one upstream call.
 */
@Service
public class WeatherService {
  static final int MAX_CITY_LENGTH = 60;
  private static final int MAX_RESPONSE_BYTES = 512 * 1024;
  private static final long PLACE_TTL_MILLIS = 6 * 60 * 60 * 1000L;
  private static final long RATE_WINDOW_MILLIS = 60_000L;
  private static final int MAX_WEATHER_ENTRIES = 512;
  private static final int MAX_PLACE_ENTRIES = 1024;

  private final WeatherProperties properties;
  private final ObjectMapper json;
  private final HttpClient http;
  private final Map<String, WeatherService.Cached<WeatherView>> weatherCache = new ConcurrentHashMap<>();
  private final Map<String, WeatherService.Cached<Place>> placeCache = new ConcurrentHashMap<>();
  private final Map<String, CompletableFuture<WeatherView>> inflight = new ConcurrentHashMap<>();
  private final Map<Long, Deque<Long>> rateWindows = new ConcurrentHashMap<>();

  record ParsedCity(String name, String province) {}
  record Coordinates(double latitude, double longitude) {}
  record Place(String label, double latitude, double longitude) {}
  record Cached<T>(T value, long expiresAt) {}
  private record GeoResult(String name, String admin1, String admin2, double latitude, double longitude) {}

  public WeatherService(WeatherProperties properties, ObjectMapper json) {
    this.properties = properties;
    this.json = json;
    int timeoutMs = Math.max(1, properties.getTimeoutMs());
    this.http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofMillis(timeoutMs))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();
  }

  public WeatherView current(long userId, String city, String unit, String latitude, String longitude) {
    if (!properties.configured()) {
      throw new ApiException(503, "WEATHER_NOT_CONFIGURED", "天气服务暂未配置");
    }
    String normalizedUnit = normalizeUnit(unit);
    Coordinates coordinates = parseCoordinates(latitude, longitude);
    String cityInput = city == null ? "" : city.trim().replace('\u3000', ' ').replaceAll("\\s+", " ");
    if (coordinates == null) {
      if (cityInput.isEmpty()) throw ApiException.invalid("请提供城市或经纬度");
      if (cityInput.length() > MAX_CITY_LENGTH) throw ApiException.invalid("城市名称不能超过 60 个字符");
    }
    if (!allowRequest(userId)) {
      throw new ApiException(429, "WEATHER_RATE_LIMITED", "天气请求过于频繁，请稍后再试");
    }

    String cacheKey = coordinates != null
        ? "coords:" + coordinate(coordinates.latitude()) + "," + coordinate(coordinates.longitude()) + "|" + normalizedUnit
        : "city:" + cityInput + "|" + normalizedUnit;
    WeatherService.Cached<WeatherView> cached = weatherCache.get(cacheKey);
    long now = System.currentTimeMillis();
    if (cached != null && cached.expiresAt() > now) return cached.value();
    return loadWeather(cacheKey, normalizedUnit, coordinates, cityInput);
  }

  private WeatherView loadWeather(String cacheKey, String unit, Coordinates coordinates, String cityInput) {
    CompletableFuture<WeatherView> mine = new CompletableFuture<>();
    CompletableFuture<WeatherView> running = inflight.putIfAbsent(cacheKey, mine);
    if (running != null) return await(running);
    try {
      WeatherView value = fetchWeather(unit, coordinates, cityInput);
      long now = System.currentTimeMillis();
      if (weatherCache.size() >= MAX_WEATHER_ENTRIES) {
        weatherCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
      }
      if (weatherCache.size() >= MAX_WEATHER_ENTRIES) weatherCache.clear();
      weatherCache.put(cacheKey, new WeatherService.Cached<>(value, now + properties.getCacheTtlMinutes() * 60_000L));
      mine.complete(value);
      return value;
    } catch (RuntimeException | Error error) {
      mine.completeExceptionally(error);
      throw error;
    } finally {
      inflight.remove(cacheKey, mine);
    }
  }

  private WeatherView await(CompletableFuture<WeatherView> future) {
    try {
      return future.get(15, TimeUnit.SECONDS);
    } catch (ExecutionException error) {
      Throwable cause = error.getCause();
      if (cause instanceof RuntimeException runtime) throw runtime;
      throw upstream();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw upstream();
    } catch (TimeoutException error) {
      throw upstream();
    }
  }

  private WeatherView fetchWeather(String unit, Coordinates coordinates, String cityInput) {
    Place place = coordinates != null ? placeByCoordinates(coordinates) : placeByCity(cityInput);
    JsonNode forecast = fetchForecast(place, unit);
    JsonNode current = forecast.path("current");
    if (!current.isObject()) throw upstream();
    JsonNode temperatureNode = current.path("temperature_2m");
    JsonNode codeNode = current.path("weather_code");
    JsonNode dayNode = current.path("is_day");
    if (!temperatureNode.isNumber() || !codeNode.isNumber() || !dayNode.isNumber()) throw upstream();
    double temperature = temperatureNode.asDouble();
    if (!Double.isFinite(temperature) || !codeNode.canConvertToInt() || !dayNode.canConvertToInt()) throw upstream();
    int code = codeNode.intValue();
    if (code < 0 || code > 99) throw upstream();
    int day = dayNode.intValue();
    if (day != 0 && day != 1) throw upstream();
    double min = "fahrenheit".equals(unit) ? -150 : -100;
    double max = "fahrenheit".equals(unit) ? 160 : 70;
    if (temperature < min || temperature > max) throw upstream();

    Instant observed = parseObservedAt(current, forecast);
    WeatherConditions.Normalized normalized = WeatherConditions.fromCode(code);
    double rounded = Math.round(temperature * 10.0) / 10.0;
    return new WeatherView(place.label(), rounded, normalized.condition(), normalized.description(),
        day == 1, observed.toString(), false);
  }

  private Place placeByCity(String input) {
    String key = "city:" + input;
    long now = System.currentTimeMillis();
    WeatherService.Cached<Place> cached = placeCache.get(key);
    if (cached != null && cached.expiresAt() > now) return cached.value();
    Place place = geocode(input);
    putPlace(key, place, now);
    return place;
  }

  private Place placeByCoordinates(Coordinates coordinates) {
    String key = "coords:" + coordinate(coordinates.latitude()) + "," + coordinate(coordinates.longitude());
    long now = System.currentTimeMillis();
    WeatherService.Cached<Place> cached = placeCache.get(key);
    if (cached != null && cached.expiresAt() > now) return cached.value();
    Place place = reverseGeocode(coordinates);
    putPlace(key, place, now);
    return place;
  }

  private void putPlace(String key, Place place, long now) {
    if (placeCache.size() >= MAX_PLACE_ENTRIES) {
      placeCache.entrySet().removeIf(entry -> entry.getValue().expiresAt() <= now);
    }
    if (placeCache.size() >= MAX_PLACE_ENTRIES) placeCache.clear();
    placeCache.put(key, new WeatherService.Cached<>(place, now + PLACE_TTL_MILLIS));
  }

  private Place geocode(String rawInput) {
    WeatherService.ParsedCity parsed = parseCityQuery(rawInput);
    if (parsed.name().isEmpty()) throw ApiException.invalid("城市名称无效");
    Map<String, String> params = new LinkedHashMap<>();
    params.put("name", parsed.name());
    params.put("count", "10");
    params.put("language", "zh");
    params.put("format", "json");
    JsonNode body = getJson(properties.getGeocodingBaseUrl(), "/v1/search", params);
    JsonNode results = body.path("results");
    if (!results.isArray()) throw cityNotFound();
    List<GeoResult> candidates = new ArrayList<>();
    for (JsonNode item : results) {
      String placeName = item.path("name").asText("").trim();
      JsonNode latitudeNode = item.path("latitude");
      JsonNode longitudeNode = item.path("longitude");
      if (placeName.isEmpty() || !latitudeNode.isNumber() || !longitudeNode.isNumber()) continue;
      double latitude = latitudeNode.asDouble();
      double longitude = longitudeNode.asDouble();
      if (!validCoordinates(latitude, longitude)) continue;
      candidates.add(new GeoResult(placeName, item.path("admin1").asText(""), item.path("admin2").asText(""),
          latitude, longitude));
    }
    if (candidates.isEmpty()) throw cityNotFound();

    List<GeoResult> matched = candidates;
    if (!parsed.province().isEmpty()) {
      matched = candidates.stream().filter(candidate -> provinceMatches(candidate, parsed.province())).toList();
      if (matched.isEmpty()) throw cityNotFound();
    }
    GeoResult selected = matched.get(0);
    String label = normalizeCityName(selected.name());
    if (label.isEmpty()) label = selected.name().trim();
    long sameName = candidates.stream()
        .filter(candidate -> normalizeCityName(candidate.name()).equals(normalizeCityName(selected.name())))
        .count();
    String province = normalizeProvince(selected.admin1().isBlank() ? selected.admin2() : selected.admin1());
    if (sameName > 1 && !province.isEmpty() && !label.contains(province)) {
      label = label + "（" + province + "）";
    }
    return new Place(label, selected.latitude(), selected.longitude());
  }

  private Place reverseGeocode(Coordinates coordinates) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("latitude", coordinate(coordinates.latitude()));
    params.put("longitude", coordinate(coordinates.longitude()));
    params.put("localityLanguage", "zh");
    JsonNode body = getJson(properties.getReverseBaseUrl(), "/data/reverse-geocode-client", params);
    String rawCity = firstNonBlank(body, "city", "locality", "principalSubdivision", "countryName");
    if (rawCity.isEmpty()) throw cityNotFound();
    String city = normalizeCityName(rawCity);
    if (city.isEmpty()) city = normalizeProvince(rawCity);
    String province = normalizeProvince(body.path("principalSubdivision").asText(""));
    String label = city;
    if (!province.isEmpty() && !province.equals(city) && !city.contains(province)) {
      label = city + "（" + province + "）";
    }
    if (label.isEmpty()) throw cityNotFound();
    return new Place(label, coordinates.latitude(), coordinates.longitude());
  }

  private JsonNode fetchForecast(Place place, String unit) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("latitude", coordinate(place.latitude()));
    params.put("longitude", coordinate(place.longitude()));
    params.put("current", "temperature_2m,weather_code,is_day");
    params.put("timezone", "auto");
    params.put("temperature_unit", unit);
    return getJson(properties.getForecastBaseUrl(), "/v1/forecast", params);
  }

  private JsonNode getJson(String baseUrl, String path, Map<String, String> query) {
    String base = baseUrl == null ? "" : baseUrl.trim();
    while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
    UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(base + path);
    query.forEach((name, value) -> builder.queryParam(name, value));
    URI uri;
    HttpRequest request;
    try {
      uri = builder.build().encode().toUri();
      request = HttpRequest.newBuilder(uri)
          .timeout(Duration.ofMillis(properties.getTimeoutMs()))
          .header("Accept", "application/json")
          .header("User-Agent", "StudyFlow-Weather/1.0")
          .GET()
          .build();
    } catch (IllegalArgumentException error) {
      throw upstream();
    }
    try {
      HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream body = response.body()) {
        if (response.statusCode() < 200 || response.statusCode() >= 300) throw upstream();
        if (body == null) throw upstream();
        byte[] bytes = body.readNBytes(MAX_RESPONSE_BYTES + 1);
        if (bytes.length > MAX_RESPONSE_BYTES) throw upstream();
        JsonNode parsed = json.readTree(bytes);
        if (parsed == null || !parsed.isObject()) throw upstream();
        return parsed;
      }
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw upstream();
    } catch (IOException | IllegalArgumentException error) {
      throw upstream();
    }
  }

  private static Instant parseObservedAt(JsonNode current, JsonNode response) {
    String time = current.path("time").asText("").trim();
    JsonNode offsetNode = response.path("utc_offset_seconds");
    if (time.isEmpty() || !offsetNode.isNumber() || !offsetNode.canConvertToInt()) throw upstream();
    try {
      LocalDateTime local = LocalDateTime.parse(time, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
      return local.toInstant(ZoneOffset.ofTotalSeconds(offsetNode.intValue()));
    } catch (DateTimeException error) {
      throw upstream();
    }
  }

  private boolean allowRequest(long userId) {
    int limit = properties.getRateLimitPerMinute();
    if (limit <= 0) return true;
    long now = System.currentTimeMillis();
    Deque<Long> window = rateWindows.computeIfAbsent(userId, ignored -> new ArrayDeque<>());
    synchronized (window) {
      long cutoff = now - RATE_WINDOW_MILLIS;
      while (!window.isEmpty() && window.peekFirst() <= cutoff) window.pollFirst();
      if (window.size() >= limit) return false;
      window.addLast(now);
      return true;
    }
  }

  private static String normalizeUnit(String unit) {
    if (unit == null || unit.isBlank()) return "celsius";
    String value = unit.trim().toLowerCase(Locale.ROOT);
    if ("celsius".equals(value) || "fahrenheit".equals(value)) return value;
    throw ApiException.invalid("温度单位仅支持 celsius 或 fahrenheit");
  }

  private Coordinates parseCoordinates(String latitude, String longitude) {
    boolean hasLatitude = latitude != null && !latitude.isBlank();
    boolean hasLongitude = longitude != null && !longitude.isBlank();
    if (!hasLatitude && !hasLongitude) return null;
    if (hasLatitude != hasLongitude) throw ApiException.invalid("请同时提供纬度和经度");
    double lat;
    double lon;
    try {
      lat = Double.parseDouble(latitude.trim());
      lon = Double.parseDouble(longitude.trim());
    } catch (NumberFormatException error) {
      throw ApiException.invalid("经纬度格式不正确");
    }
    if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
      throw ApiException.invalid("经纬度超出范围");
    }
    return new Coordinates(roundTo(lat, 1), roundTo(lon, 1));
  }

  static ParsedCity parseCityQuery(String raw) {
    String value = raw == null ? "" : raw.trim().replace('\u3000', ' ').replaceAll("\\s+", " ");
    String hint = "";
    int open = -1;
    for (int i = 0; i < value.length(); i++) {
      char ch = value.charAt(i);
      if (ch == '（' || ch == '(') { open = i; break; }
    }
    if (open >= 0) {
      int close = Math.max(value.lastIndexOf('）'), value.lastIndexOf(')'));
      hint = close > open ? value.substring(open + 1, close).trim() : value.substring(open + 1).trim();
      value = value.substring(0, open).trim();
    }
    return new ParsedCity(normalizeCityName(value), normalizeProvince(hint));
  }

  static String normalizeCityName(String value) {
    String name = value == null ? "" : value.trim();
    if (name.length() > 1 && name.endsWith("市")) name = name.substring(0, name.length() - 1).trim();
    return name;
  }

  static String normalizeProvince(String value) {
    String province = value == null ? "" : value.trim();
    for (String suffix : List.of("特别行政区", "维吾尔自治区", "壮族自治区", "回族自治区", "自治区", "省", "市")) {
      if (province.length() > suffix.length() && province.endsWith(suffix)) {
        province = province.substring(0, province.length() - suffix.length()).trim();
        break;
      }
    }
    return province;
  }

  private static boolean provinceMatches(GeoResult candidate, String hint) {
    String admin1 = normalizeProvince(candidate.admin1());
    String admin2 = normalizeProvince(candidate.admin2());
    return (!admin1.isEmpty() && (admin1.contains(hint) || hint.contains(admin1)))
        || (!admin2.isEmpty() && (admin2.contains(hint) || hint.contains(admin2)));
  }

  private static String firstNonBlank(JsonNode node, String... fields) {
    for (String field : fields) {
      String value = node.path(field).asText("").trim();
      if (!value.isEmpty()) return value;
    }
    return "";
  }

  private static boolean validCoordinates(double latitude, double longitude) {
    return Double.isFinite(latitude) && Double.isFinite(longitude)
        && latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180;
  }

  private static double roundTo(double value, int scale) {
    return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP).doubleValue();
  }

  private static String coordinate(double value) {
    return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  private static ApiException cityNotFound() {
    return new ApiException(404, "WEATHER_CITY_NOT_FOUND", "未找到该城市");
  }

  private static ApiException upstream() {
    return new ApiException(502, "WEATHER_UPSTREAM_ERROR", "天气服务暂时不可用");
  }
}
