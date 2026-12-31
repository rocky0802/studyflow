package com.studyflow.location.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.common.ratelimit.MinuteRateLimiter;
import com.studyflow.location.config.GeocodingProperties;
import com.studyflow.location.vo.LocationVO;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
public class GeocodingClient {
  private static final Set<String> MUNICIPALITIES = Set.of("北京市", "上海市", "天津市", "重庆市");
  private static final Set<String> SUPPORTED_PROVIDERS = Set.of("amap", "mapbox");

  private final GeocodingProperties properties;
  private final ObjectMapper json;
  private volatile CloseableHttpClient http;
  private final MinuteRateLimiter limiter;
  private final Map<String, CachedLocation> cache = new ConcurrentHashMap<>();

  public GeocodingClient(GeocodingProperties properties, ObjectMapper json) {
    this.properties = properties;
    this.json = json;
    this.limiter = new MinuteRateLimiter(properties.requestsPerMinute());
  }

  public boolean configured() {
    return switch (provider()) {
      case "amap" -> !blank(properties.amapKey());
      case "mapbox" -> !blank(properties.mapboxToken());
      default -> false;
    };
  }

  public void requireConfigured() {
    if (!configured()) {
      throw new ApiException(503, "MAP_NOT_CONFIGURED", "地图服务尚未配置");
    }
  }

  public LocationVO reverse(BigDecimal latitude, BigDecimal longitude, String timezone) {
    requireConfigured();
    String provider = provider();
    String normalizedTimezone = blank(timezone) ? "" : timezone.trim();
    String cacheKey = cacheKey(provider, latitude, longitude, normalizedTimezone);
    CachedLocation cached = cache.get(cacheKey);
    if (cached != null && cached.expiresAt() > System.currentTimeMillis()) {
      return cached.location();
    }
    LocationVO resolved = "mapbox".equals(provider)
        ? reverseWithMapbox(latitude, longitude, timezone)
        : reverseWithAmap(latitude, longitude, timezone, properties.amapKey());
    if (cache.size() > 512) cache.clear();
    cache.put(cacheKey, new CachedLocation(resolved,
        System.currentTimeMillis() + Math.max(1, properties.cacheMinutes()) * 60_000L));
    return resolved;
  }

  // Personal credentials bypass the shared cache so replacement takes effect immediately.
  public LocationVO reverseWithAmap(BigDecimal latitude, BigDecimal longitude, String timezone, String key) {
    String converted = amapGet("/v3/assistant/coordinate/convert", Map.of(
        "locations", formatCoordinate(longitude) + "," + formatCoordinate(latitude),
        "coordsys", "gps",
        "output", "JSON",
        "key", key));
    BigDecimal[] location = parseCoordinatePair(converted);
    if (location == null) location = wgs84ToGcj02(latitude, longitude);

    JsonNode response = amapGetJson("/v3/geocode/regeo", Map.of(
        "location", formatCoordinate(location[1]) + "," + formatCoordinate(location[0]),
        "extensions", "base",
        "output", "JSON",
        "key", key));
    JsonNode component = response.path("regeocode").path("addressComponent");
    if (!component.isObject()) throw upstreamError("逆地理编码服务异常");

    String country = text(component, "country");
    String province = text(component, "province");
    String city = text(component, "city");
    String district = text(component, "district");
    String adcode = text(component, "adcode");
    String cityCode = domesticCityCode(adcode);
    String countryCode = countryCode(province, adcode);
    if (countryCode == null && "中国".equals(country)) countryCode = "CN";
    if (country == null && countryCode != null) country = "中国";
    city = normalizeAmapCity(city, province, district);
    if (blank(city)) throw upstreamError("逆地理编码服务异常");
    String cityTimezone = timezoneFor(countryCode);
    return new LocationVO(blank(country) ? null : country, countryCode, blank(province) ? null : province, city,
        cityCode, cityTimezone != null ? cityTimezone : timezone, null, null);
  }

  private LocationVO reverseWithMapbox(BigDecimal latitude, BigDecimal longitude, String timezone) {
    Map<String, String> params = new LinkedHashMap<>();
    params.put("longitude", formatCoordinate(longitude));
    params.put("latitude", formatCoordinate(latitude));
    params.put("types", "place,locality");
    params.put("permanent", "true");
    params.put("language", "zh-Hans");
    params.put("access_token", properties.mapboxToken());
    JsonNode response = requestJson(URI.create(baseUrl(properties.mapboxBaseUrl())
        + "/search/geocode/v6/reverse?" + query(params)));
    JsonNode feature = response.path("features").path(0);
    JsonNode props = feature.path("properties");
    if (!props.isObject()) throw upstreamError("逆地理编码服务异常");
    JsonNode context = props.path("context");
    String featureType = props.path("feature_type").asText("");
    String country = nodeText(context.path("country"), "name");
    String countryCode = nodeText(context.path("country"), "country_code");
    String province = nodeText(context.path("region"), "name");
    String city = nodeText(context.path("place"), "name");
    if (blank(city) && Set.of("place", "locality").contains(featureType)) city = text(props, "name");
    if (blank(city)) city = nodeText(context.path("locality"), "name");
    if (blank(city)) throw upstreamError("逆地理编码服务异常");
    if (countryCode != null) countryCode = countryCode.toUpperCase(Locale.ROOT);
    String cityCode = nodeText(context.path("place"), "mapbox_id");
    if (blank(cityCode) && Set.of("place", "locality").contains(featureType)) cityCode = text(props, "mapbox_id");
    if (blank(cityCode)) cityCode = text(feature, "id");
    return new LocationVO(nullIfBlank(country), nullIfBlank(countryCode), nullIfBlank(province), city.trim(),
        nullIfBlank(cityCode), timezone, null, null);
  }

  private String amapGet(String path, Map<String, String> params) {
    JsonNode value = amapGetJson(path, params);
    return value.path("locations").asText(null);
  }

  private JsonNode amapGetJson(String path, Map<String, String> params) {
    JsonNode result = requestJson(URI.create(baseUrl(properties.amapBaseUrl()) + path + "?" + query(params)));
    if (result.path("status").asInt(0) == 1) return result;
    String code = result.path("infocode").asText("");
    if (Set.of("10003", "10004", "10010", "10014", "10015", "10019", "10020", "10029", "10044", "10045").contains(code)) {
      throw new ApiException(429, "MAP_RATE_LIMITED", "地图服务请求过于频繁，请稍后重试");
    }
    if (Set.of("10001", "10002", "10005", "10006", "10007", "10008", "10009", "10012", "10013", "10026", "10041").contains(code)) {
      throw new ApiException(503, "MAP_CONFIGURATION_ERROR", "地图服务凭证或权限配置错误");
    }
    throw upstreamError("逆地理编码服务异常");
  }

  private JsonNode requestJson(URI uri) {
    acquirePermit();
    HttpGet request = new HttpGet(uri);
    request.setHeader("Accept", "application/json");
    try {
      return http().execute(request, response -> {
        if (response.getCode() == 429) {
          throw new ApiException(429, "MAP_RATE_LIMITED", "地图服务请求过于频繁，请稍后重试");
        }
        if (response.getCode() == 401 || response.getCode() == 403) {
          throw new ApiException(503, "MAP_CONFIGURATION_ERROR", "地图服务凭证或权限配置错误");
        }
        if (response.getCode() < 200 || response.getCode() >= 300) {
          throw upstreamError("逆地理编码服务异常");
        }
        HttpEntity entity = response.getEntity();
        if (entity == null) throw upstreamError("逆地理编码服务异常");
        JsonNode body = json.readTree(EntityUtils.toString(entity, StandardCharsets.UTF_8));
        if (body == null || !body.isObject()) throw upstreamError("逆地理编码服务异常");
        return body;
      });
    } catch (JsonProcessingException e) {
      throw new ApiException(502,"GEOCODING_UPSTREAM_ERROR","逆地理编码服务异常",e);
    } catch (SocketTimeoutException e) {
      throw new ApiException(504, "MAP_TIMEOUT", "逆地理编码服务超时，请稍后重试",e);
    } catch (IOException e) {
      if (isTimeout(e)) throw new ApiException(504, "MAP_TIMEOUT", "逆地理编码服务超时，请稍后重试",e);
      throw new ApiException(503, "MAP_UNAVAILABLE", "无法连接地图服务，请稍后重试",e);
    }
  }

  private void acquirePermit() {
    if (!limiter.tryAcquire(System.currentTimeMillis())) {
      throw new ApiException(429, "MAP_RATE_LIMITED",
          "地图服务请求过于频繁，请 " + Math.max(1, properties.rateLimitRetryAfterSeconds()) + " 秒后重试");
    }
  }

  private String provider() {
    String value = properties.provider() == null ? "amap" : properties.provider().trim().toLowerCase(Locale.ROOT);
    if (!SUPPORTED_PROVIDERS.contains(value)) {
      throw new ApiException(503, "MAP_NOT_CONFIGURED", "地图服务尚未配置");
    }
    return value;
  }

  private static String normalizeAmapCity(String city, String province, String district) {
    if ("香港特别行政区".equals(province)) return "香港";
    if ("澳门特别行政区".equals(province)) return "澳门";
    if (!blank(province) && MUNICIPALITIES.contains(province.trim())) return province.trim();
    if (!blank(city)) return city.trim();
    return !blank(district) && (district.endsWith("市") || district.endsWith("县")) ? district.trim() : null;
  }

  private static String domesticCityCode(String adcode) {
    if (adcode == null || !adcode.matches("[0-9]{6}")) return null;
    String provincePrefix = adcode.substring(0, 2);
    if (Set.of("11", "12", "31", "50", "71", "81", "82").contains(provincePrefix)) return provincePrefix + "0000";
    if (adcode.startsWith("90", 2)) return adcode;
    return adcode.substring(0, 4) + "00";
  }

  private static String countryCode(String province, String adcode) {
    if ("香港特别行政区".equals(province)) return "HK";
    if ("澳门特别行政区".equals(province)) return "MO";
    if ("台湾省".equals(province)) return "TW";
    if (adcode != null && adcode.matches("[0-9]{6}")) return "CN";
    return null;
  }

  private static String timezoneFor(String countryCode) {
    if ("HK".equals(countryCode)) return "Asia/Hong_Kong";
    if ("MO".equals(countryCode)) return "Asia/Macau";
    if ("TW".equals(countryCode)) return "Asia/Taipei";
    if ("CN".equals(countryCode)) return "Asia/Shanghai";
    return null;
  }

  private static BigDecimal[] parseCoordinatePair(String value) {
    if (blank(value)) return null;
    String[] parts = value.split(",");
    if (parts.length != 2) return null;
    try {
      // Keep an internal [latitude, longitude] order; AMap responses use [longitude, latitude].
      return new BigDecimal[] { new BigDecimal(parts[1].trim()), new BigDecimal(parts[0].trim()) };
    } catch (NumberFormatException e) {
      return null;
    }
  }

  /** WGS84 (browser GPS) to GCJ-02 (AMap input); overseas coordinates are returned unchanged. */
  static BigDecimal[] wgs84ToGcj02(BigDecimal latitude, BigDecimal longitude) {
    double lat = latitude.doubleValue();
    double lon = longitude.doubleValue();
    if (outsideChina(lat, lon)) return new BigDecimal[] { latitude, longitude };
    double a = 6378245.0;
    double ee = 0.00669342162296594323;
    double dLat = transformLat(lon - 105.0, lat - 35.0);
    double dLon = transformLon(lon - 105.0, lat - 35.0);
    double radLat = lat / 180.0 * Math.PI;
    double magic = Math.sin(radLat);
    magic = 1 - ee * magic * magic;
    double sqrtMagic = Math.sqrt(magic);
    dLat = (dLat * 180.0) / ((a * (1 - ee)) / (magic * sqrtMagic) * Math.PI);
    dLon = (dLon * 180.0) / (a / sqrtMagic * Math.cos(radLat) * Math.PI);
    return new BigDecimal[] {
        BigDecimal.valueOf(lat + dLat).setScale(8, RoundingMode.HALF_UP),
        BigDecimal.valueOf(lon + dLon).setScale(8, RoundingMode.HALF_UP)};
  }

  private static boolean outsideChina(double lat, double lon) {
    return lon < 72.004 || lon > 137.8347 || lat < 0.8293 || lat > 55.8271;
  }

  private static double transformLat(double x, double y) {
    double value = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * Math.sqrt(Math.abs(x));
    value += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
    value += (20.0 * Math.sin(y * Math.PI) + 40.0 * Math.sin(y / 3.0 * Math.PI)) * 2.0 / 3.0;
    value += (160.0 * Math.sin(y / 12.0 * Math.PI) + 320 * Math.sin(y * Math.PI / 30.0)) * 2.0 / 3.0;
    return value;
  }

  private static double transformLon(double x, double y) {
    double value = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * Math.sqrt(Math.abs(x));
    value += (20.0 * Math.sin(6.0 * x * Math.PI) + 20.0 * Math.sin(2.0 * x * Math.PI)) * 2.0 / 3.0;
    value += (20.0 * Math.sin(x * Math.PI) + 40.0 * Math.sin(x / 3.0 * Math.PI)) * 2.0 / 3.0;
    value += (150.0 * Math.sin(x / 12.0 * Math.PI) + 300.0 * Math.sin(x / 30.0 * Math.PI)) * 2.0 / 3.0;
    return value;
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

  private static String formatCoordinate(BigDecimal value) {
    return value.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  private static String cityKey(BigDecimal value) {
    return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  public static String cacheKey(String provider, BigDecimal latitude, BigDecimal longitude, String timezone) {
    String normalizedTimezone = timezone == null ? "" : timezone.trim();
    return provider + ":" + cityKey(latitude) + ":" + cityKey(longitude) + ":" + normalizedTimezone;
  }

  private CloseableHttpClient http() {
    CloseableHttpClient value = http;
    if (value != null) return value;
    synchronized (this) {
      if (http == null) {
        Duration connect = nonNegative(properties.connectTimeout());
        Duration read = nonNegative(properties.readTimeout());
        http = HttpClients.custom()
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
      return http;
    }
  }

  @PreDestroy
  public void close() {
    CloseableHttpClient value = http;
    if (value == null) return;
    try {
      value.close();
    } catch (IOException ignored) {
      // The client is being discarded during application shutdown.
    }
  }

  private static boolean isTimeout(Throwable error) {
    Throwable current = error;
    while (current != null) {
      if (current instanceof SocketTimeoutException) return true;
      current = current.getCause();
    }
    return false;
  }

  private static String baseUrl(String value) {
    return value == null ? "" : value.replaceAll("/+$", "");
  }

  private static Duration nonNegative(Duration value) {
    return value == null || value.isNegative() || value.isZero() ? Duration.ofSeconds(3) : value;
  }

  private static String text(JsonNode value, String field) {
    JsonNode child = value == null ? null : value.get(field);
    return child != null && child.isTextual() && !child.asText().isBlank() ? child.asText().trim() : null;
  }

  private static String nodeText(JsonNode value, String field) {
    return text(value, field);
  }

  private static String nullIfBlank(String value) {
    return blank(value) ? null : value.trim();
  }

  private static boolean blank(String value) {
    return value == null || value.isBlank();
  }

  private static ApiException upstreamError(String message) {
    return new ApiException(502, "GEOCODING_UPSTREAM_ERROR", message);
  }

  private record CachedLocation(LocationVO location, long expiresAt) {
  }
}
