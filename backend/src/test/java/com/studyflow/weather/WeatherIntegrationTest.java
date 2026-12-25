package com.studyflow.weather;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:studyflowweather;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.sql.init.mode=never",
    "spring.flyway.enabled=false",
    "studyflow.weather.timeout-ms=600",
    "studyflow.weather.rate-limit-per-minute=3",
    "studyflow.weather.cache-ttl-minutes=20"
})
@AutoConfigureMockMvc
class WeatherIntegrationTest {
  static final ObjectMapper JSON = new ObjectMapper();
  static final HttpServer upstream;
  static final AtomicInteger geoHits = new AtomicInteger();
  static final AtomicInteger forecastHits = new AtomicInteger();
  static final AtomicInteger reverseHits = new AtomicInteger();
  static final List<String> forecastQueries = new CopyOnWriteArrayList<>();
  static final AtomicLong nextUser = new AtomicLong(1000);
  static volatile String mode = "ok";

  static {
    try {
      upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
      upstream.setExecutor(Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "mock-weather");
        thread.setDaemon(true);
        return thread;
      }));
      upstream.createContext("/geo/v1/search", WeatherIntegrationTest::handleGeo);
      upstream.createContext("/forecast/v1/forecast", WeatherIntegrationTest::handleForecast);
      upstream.createContext("/reverse/data/reverse-geocode-client", WeatherIntegrationTest::handleReverse);
      upstream.start();
    } catch (IOException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  @DynamicPropertySource
  static void weatherEndpoints(DynamicPropertyRegistry registry) {
    String origin = "http://127.0.0.1:" + upstream.getAddress().getPort();
    registry.add("studyflow.weather.geocoding-base-url", () -> origin + "/geo");
    registry.add("studyflow.weather.forecast-base-url", () -> origin + "/forecast");
    registry.add("studyflow.weather.reverse-base-url", () -> origin + "/reverse");
  }

  @Autowired
  JdbcTemplate jdbc;

  @Autowired
  MockMvc mvc;

  record TestSession(String token, long userId) {}

  @BeforeEach
  void reset() throws Exception {
    jdbc.execute("DROP ALL OBJECTS");
    String ddl = Files.readString(Path.of("src/main/resources/schema-h2.sql"));
    for (String statement : ddl.split(";")) {
      if (!statement.isBlank()) jdbc.execute(statement);
    }
    mode = "ok";
    geoHits.set(0);
    forecastHits.set(0);
    reverseHits.set(0);
    forecastQueries.clear();
  }

  TestSession newSession() {
    long userId = nextUser.incrementAndGet();
    String email = "weather" + userId + "@example.test";
    jdbc.update("INSERT INTO studyflow_users(id,email,provider) VALUES (?,?,'email')", userId, email);
    jdbc.update("INSERT INTO studyflow_user_id_registry(user_id) VALUES (?)", userId);
    String token = (UUID.randomUUID().toString() + UUID.randomUUID().toString()).replace("-", "");
    jdbc.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?,?,?)",
        token, email, Timestamp.from(Instant.now().plusSeconds(3600)));
    return new TestSession(token, userId);
  }

  ResultActions request(String token, String... pairs) throws Exception {
    MockHttpServletRequestBuilder builder = get("/api/weather/current");
    for (int index = 0; index + 1 < pairs.length; index += 2) {
      builder.param(pairs[index], pairs[index + 1]);
    }
    if (token != null) builder.header("Authorization", "Bearer " + token);
    return mvc.perform(builder.accept(MediaType.APPLICATION_JSON));
  }

  @Test
  void rejectsUnauthenticatedRequest() throws Exception {
    mvc.perform(get("/api/weather/current").param("city", "杭州").param("unit", "celsius"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    assertEquals(0, geoHits.get());
  }

  @Test
  void returnsNormalizedCityWeatherAndCachesByCityAndUnit() throws Exception {
    TestSession session = newSession();
    request(session.token(), "city", "杭州", "unit", "celsius")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.city").value("杭州（浙江）"))
        .andExpect(jsonPath("$.data.temperature").value(19.4))
        .andExpect(jsonPath("$.data.condition").value("partly-cloudy"))
        .andExpect(jsonPath("$.data.description").value("多云"))
        .andExpect(jsonPath("$.data.isDay").value(true))
        .andExpect(jsonPath("$.data.observedAt").value("2026-12-25T07:30:00Z"))
        .andExpect(jsonPath("$.data.demo").value(false));
    assertEquals(1, geoHits.get());
    assertEquals(1, forecastHits.get());
    assertTrue(forecastQueries.get(0).contains("temperature_unit=celsius"));

    request(session.token(), "city", "杭州", "unit", "celsius").andExpect(status().isOk());
    assertEquals(1, geoHits.get(), "cached weather must not call geocoding again");
    assertEquals(1, forecastHits.get(), "cached weather must not call forecast again");
  }

  @Test
  void usesRequestedUnitAndSeparateCacheEntry() throws Exception {
    TestSession session = newSession();
    request(session.token(), "city", "上海", "unit", "fahrenheit")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.temperature").value(66.9));
    assertTrue(forecastQueries.get(0).contains("temperature_unit=fahrenheit"));
    request(session.token(), "city", "上海", "unit", "celsius")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.temperature").value(19.4));
    assertEquals(2, forecastHits.get());
    assertTrue(forecastQueries.get(1).contains("temperature_unit=celsius"));
  }

  @Test
  void resolvesCoordinatesToReusableCityLabel() throws Exception {
    TestSession session = newSession();
    request(session.token(), "latitude", "30.2741", "longitude", "120.1553", "unit", "celsius")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("杭州（浙江）"));
    assertEquals(1, reverseHits.get());
    assertEquals(0, geoHits.get(), "coordinates must not geocode a city name");
    String query = forecastQueries.get(0);
    assertTrue(query.contains("latitude=30.3"), query);
    assertTrue(query.contains("longitude=120.2"), query);

    request(session.token(), "city", "杭州（浙江）", "unit", "celsius")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("杭州（浙江）"));
    assertEquals(1, geoHits.get());
    assertEquals(2, forecastHits.get());
  }

  @Test
  void unknownCityReturns404() throws Exception {
    TestSession session = newSession();
    request(session.token(), "city", "不存在", "unit", "celsius")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.code").value("WEATHER_CITY_NOT_FOUND"));
  }

  @Test
  void invalidParametersReturn400() throws Exception {
    String[][] cases = {
        {"unit", "celsius"},
        {"city", "杭州", "unit", "kelvin"},
        {"latitude", "30.3", "unit", "celsius"},
        {"city", "杭州", "latitude", "abc", "longitude", "120.2"},
        {"city", "杭州", "latitude", "91", "longitude", "120.2"},
        {"city", "杭".repeat(61), "unit", "celsius"}
    };
    for (String[] pairs : cases) {
      TestSession session = newSession();
      request(session.token(), pairs)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.success").value(false))
          .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }
  }

  @Test
  void upstreamErrorReturns502() throws Exception {
    TestSession session = newSession();
    mode = "upstream-error";
    request(session.token(), "city", "错误市", "unit", "celsius")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.code").value("WEATHER_UPSTREAM_ERROR"));
  }

  @Test
  void upstreamTimeoutReturns502() throws Exception {
    TestSession session = newSession();
    mode = "slow";
    request(session.token(), "city", "慢城市", "unit", "celsius")
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.code").value("WEATHER_UPSTREAM_ERROR"));
  }

  @Test
  void rateLimitsRequestsPerUser() throws Exception {
    TestSession session = newSession();
    for (int index = 0; index < 3; index++) {
      request(session.token(), "city", "广州", "unit", "celsius").andExpect(status().isOk());
    }
    request(session.token(), "city", "广州", "unit", "celsius")
        .andExpect(status().isTooManyRequests())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.code").value("WEATHER_RATE_LIMITED"));
    TestSession other = newSession();
    request(other.token(), "city", "北京", "unit", "celsius").andExpect(status().isOk());
  }

  static void handleGeo(HttpExchange exchange) throws IOException {
    geoHits.incrementAndGet();
    try {
      if ("upstream-error".equals(mode)) {
        send(exchange, 500, "{\"error\":true}".getBytes(StandardCharsets.UTF_8));
        return;
      }
      String name = param(exchange.getRequestURI().getRawQuery(), "name");
      ObjectNode body = JSON.createObjectNode();
      ArrayNode results = body.putArray("results");
      switch (name) {
        case "杭州" -> {
          addGeo(results, "杭州", "浙江", "杭州市", 30.29365, 120.16142);
          addGeo(results, "杭州", "四川", "甘孜藏族自治州", 30.06517, 102.19527);
        }
        case "不存在" -> { }
        case "北京" -> addGeo(results, "北京", "北京", "北京市", 39.9042, 116.4074);
        default -> addGeo(results, name, "测试省", "", 30.0, 120.0);
      }
      send(exchange, 200, JSON.writeValueAsBytes(body));
    } catch (Exception error) {
      try { send(exchange, 500, new byte[0]); } catch (IOException ignored) { }
    }
  }

  static void handleForecast(HttpExchange exchange) throws IOException {
    forecastHits.incrementAndGet();
    String rawQuery = exchange.getRequestURI().getRawQuery();
    forecastQueries.add(rawQuery == null ? "" : rawQuery);
    try {
      if ("upstream-error".equals(mode)) {
        send(exchange, 500, "{}".getBytes(StandardCharsets.UTF_8));
        return;
      }
      if ("slow".equals(mode)) Thread.sleep(1500);
      String unit = param(rawQuery, "temperature_unit");
      ObjectNode root = JSON.createObjectNode();
      root.put("utc_offset_seconds", 28800);
      root.put("timezone", "Asia/Shanghai");
      ObjectNode current = root.putObject("current");
      current.put("time", "2026-12-25T15:30");
      current.put("temperature_2m", "fahrenheit".equals(unit) ? 66.9 : 19.4);
      current.put("weather_code", 2);
      current.put("is_day", 1);
      send(exchange, 200, JSON.writeValueAsBytes(root));
    } catch (Exception ignored) {
      // The client may have timed out and closed the connection; closing the exchange is enough.
    }
  }

  static void handleReverse(HttpExchange exchange) throws IOException {
    reverseHits.incrementAndGet();
    if ("upstream-error".equals(mode)) {
      send(exchange, 500, "{}".getBytes(StandardCharsets.UTF_8));
      return;
    }
    ObjectNode root = JSON.createObjectNode();
    root.put("city", "杭州市");
    root.put("principalSubdivision", "浙江省");
    root.put("locality", "上城区");
    root.put("countryName", "中华人民共和国");
    send(exchange, 200, JSON.writeValueAsBytes(root));
  }

  static void addGeo(ArrayNode results, String name, String admin1, String admin2, double latitude, double longitude) {
    ObjectNode item = results.addObject();
    item.put("name", name);
    item.put("admin1", admin1);
    item.put("admin2", admin2);
    item.put("latitude", latitude);
    item.put("longitude", longitude);
    item.put("country", "中国");
  }

  static String param(String rawQuery, String name) {
    if (rawQuery == null) return "";
    for (String pair : rawQuery.split("&")) {
      int equals = pair.indexOf('=');
      String key = equals >= 0 ? pair.substring(0, equals) : pair;
      if (!key.equals(name)) continue;
      String value = equals >= 0 ? pair.substring(equals + 1) : "";
      return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
    return "";
  }

  static void send(HttpExchange exchange, int status, byte[] body) throws IOException {
    exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
    if (body.length == 0) {
      exchange.sendResponseHeaders(status, -1);
      exchange.close();
      return;
    }
    exchange.sendResponseHeaders(status, body.length);
    try (OutputStream output = exchange.getResponseBody()) {
      output.write(body);
    }
    exchange.close();
  }
}
