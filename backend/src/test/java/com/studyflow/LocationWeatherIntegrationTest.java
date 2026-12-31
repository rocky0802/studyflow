package com.studyflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.location.client.GeocodingClient;
import com.studyflow.location.config.GeocodingProperties;
import com.studyflow.common.ApiException;
import com.studyflow.bot.QqBotTokenService;
import com.studyflow.bot.QqOfficialBotService;
import com.studyflow.bot.QqOfficialGatewayManager;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.http.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
    "spring.datasource.url=jdbc:h2:mem:locationweather;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.sql.init.mode=never",
    "spring.flyway.enabled=false",
    "studyflow.ai.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "studyflow.location.geocoding.provider=amap",
    "studyflow.location.geocoding.amap-key=test-amap-key"
})
@AutoConfigureMockMvc
class LocationWeatherIntegrationTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final ServerSocket UPSTREAM;
  private static final ExecutorService UPSTREAM_EXECUTOR = Executors.newCachedThreadPool(r -> {
    Thread thread = new Thread(r, "location-weather-fixture");
    thread.setDaemon(true);
    return thread;
  });
  private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
  private static final List<java.net.URI> REQUEST_URIS = new CopyOnWriteArrayList<>();
  private static final AtomicBoolean FAIL_FORECAST = new AtomicBoolean(false);
  private static final AtomicBoolean EMPTY_CITY = new AtomicBoolean(false);

  static {
    try {
      UPSTREAM = new ServerSocket();
      UPSTREAM.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0));
      UPSTREAM_EXECUTOR.execute(() -> acceptConnections(UPSTREAM));
    } catch (IOException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  @DynamicPropertySource
  static void upstreamProperties(DynamicPropertyRegistry properties) {
    String base = "http://127.0.0.1:" + UPSTREAM.getLocalPort();
    properties.add("studyflow.location.geocoding.amap-base-url", () -> base);
    properties.add("studyflow.weather.forecast-base-url", () -> base);
    properties.add("studyflow.weather.geocoding-base-url", () -> base);
    properties.add("studyflow.weather.cache-minutes", () -> "20");
  }

  @Autowired MockMvc mvc;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
  @MockBean com.studyflow.tasks.TaskScheduler taskScheduler;
  @MockBean QqBotTokenService qqBotTokenService;
  @MockBean QqOfficialBotService qqOfficialBotService;
  @MockBean QqOfficialGatewayManager qqOfficialGatewayManager;
  String userOneToken;
  String userTwoToken;

  @AfterAll
  static void stopUpstream() {
    try {
      UPSTREAM.close();
    } catch (IOException ignored) {
      // The fixture is already stopped.
    }
    UPSTREAM_EXECUTOR.shutdownNow();
  }

  @BeforeEach
  void resetDatabase() throws Exception {
    jdbc.execute("DROP ALL OBJECTS");
    String ddl = Files.readString(Path.of("src/main/resources/schema-h2.sql"));
    for (String statement : ddl.split(";")) if (!statement.isBlank()) jdbc.execute(statement);
    jdbc.update("INSERT INTO studyflow_users(id,username,email,provider) VALUES (101,'One','one@location.test','email'),(102,'Two','two@location.test','email')");
    jdbc.update("INSERT INTO studyflow_user_id_registry(user_id) VALUES (101),(102)");
    userOneToken = token("one@location.test");
    userTwoToken = token("two@location.test");
    REQUESTS.clear();
    REQUEST_URIS.clear();
    FAIL_FORECAST.set(false);
    EMPTY_CITY.set(false);
  }

  @Test
  void personalAmapKeyIsPrivateReplacedAndRemovedWithoutChangingTheCity() throws Exception {
    String endpoint = "/api/location/amap-key";
    String owner = "Bearer " + userOneToken;
    String other = "Bearer " + userTwoToken;
    String coords = "{\"latitude\":25.12,\"longitude\":102.81}";
    mvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
    mvc.perform(put(endpoint).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
        .content("{\"key\":\"bad\"}")).andExpect(status().isBadRequest());
    for (String key : List.of("local-fixture-amap-01", "local-fixture-amap-02")) {
      var response = mvc.perform(put(endpoint).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
          .content(JSON.writeValueAsBytes(java.util.Map.of("key", key))))
          .andExpect(status().isOk()).andExpect(jsonPath("$.data.personalConfigured").value(true))
          .andReturn().getResponse().getContentAsString();
      assertFalse(response.contains(key));
      String stored = jdbc.queryForObject("SELECT encrypted_amap_key FROM studyflow_user_preferences WHERE user_id=101", String.class);
      assertTrue(stored.startsWith("v1:") && !stored.contains(key));
      mvc.perform(get(endpoint).header("Authorization", owner)).andExpect(status().isOk())
          .andExpect(jsonPath("$.data.personalConfigured").value(true)).andExpect(jsonPath("$.data.key").doesNotExist());
      mvc.perform(get(endpoint).header("Authorization", other)).andExpect(status().isOk())
          .andExpect(jsonPath("$.data.personalConfigured").value(false));
      REQUEST_URIS.clear();
      mvc.perform(post("/api/location/reverse-geocode/save").header("Authorization", owner)
          .contentType(MediaType.APPLICATION_JSON).content(coords)).andExpect(status().isOk());
      assertEquals(2, REQUEST_URIS.size());
      assertTrue(REQUEST_URIS.stream().allMatch(uri -> uri.getQuery().contains("key=" + key)));
    }
    mvc.perform(delete(endpoint).header("Authorization", other)).andExpect(status().isOk());
    mvc.perform(get(endpoint).header("Authorization", owner)).andExpect(jsonPath("$.data.personalConfigured").value(true));
    mvc.perform(delete(endpoint).header("Authorization", owner)).andExpect(status().isOk())
        .andExpect(jsonPath("$.data.personalConfigured").value(false));
    assertTrue(jdbc.queryForObject("SELECT city='昆明市' AND encrypted_amap_key IS NULL FROM studyflow_user_preferences WHERE user_id=101", Boolean.class));
    REQUEST_URIS.clear();
    mvc.perform(post("/api/location/reverse-geocode").header("Authorization", owner)
        .contentType(MediaType.APPLICATION_JSON).content(coords)).andExpect(status().isOk());
    assertEquals(2, REQUEST_URIS.size());
    assertTrue(REQUEST_URIS.stream().allMatch(uri -> uri.getQuery().contains("key=test-amap-key")));
  }

  @Test
  void reverseGeocodeNormalizesCityAndPersistsOnlyCityLevelDataPerUser() throws Exception {
    MvcResult response = mvc.perform(post("/api/location/reverse-geocode/save")
            .header("Authorization", "Bearer " + userOneToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"latitude\":25.0389,\"longitude\":102.7183}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.country").value("中国"))
        .andExpect(jsonPath("$.data.countryCode").value("CN"))
        .andExpect(jsonPath("$.data.province").value("云南省"))
        .andExpect(jsonPath("$.data.city").value("昆明市"))
        .andExpect(jsonPath("$.data.cityCode").value("530100"))
        .andExpect(jsonPath("$.data.timezone").value("Asia/Shanghai"))
        .andReturn();
    String body = response.getResponse().getContentAsString(StandardCharsets.UTF_8);
    assertFalse(body.matches("(?s).*25\\.0.*102\\.7.*"), "precision coordinates must not be returned");
    assertEquals(2, REQUEST_URIS.size(), "one coordinate conversion and one reverse geocode request");
    java.net.URI conversion = REQUEST_URIS.get(0);
    assertTrue(conversion.getPath().endsWith("/v3/assistant/coordinate/convert"));
    String conversionQuery = java.net.URLDecoder.decode(conversion.getRawQuery(), StandardCharsets.UTF_8);
    assertTrue(conversionQuery.contains("locations=102.7183,25.0389"), "AMap must receive raw browser WGS84 coordinates");
    assertTrue(conversionQuery.contains("coordsys=gps"));
    java.net.URI reverse = REQUEST_URIS.get(1);
    String reverseQuery = java.net.URLDecoder.decode(reverse.getRawQuery(), StandardCharsets.UTF_8);
    assertTrue(reverse.getPath().endsWith("/v3/geocode/regeo"));
    assertTrue(reverseQuery.contains("location=102.720214,25.04048"),
        "reverse geocoding must use converted coordinates");

    assertTrue(jdbc.queryForObject("SELECT city='昆明市' AND city_code='530100' AND location_source='GEOLOCATION' FROM studyflow_user_preferences WHERE user_id=101", Boolean.class));
    mvc.perform(get("/api/location/current").header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").value("昆明市"));

    mvc.perform(post("/api/location/manual")
            .header("Authorization", "Bearer " + userTwoToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"city\":\"Berlin\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("Berlin"))
        .andExpect(jsonPath("$.data.source").value("MANUAL"));

    assertTrue(jdbc.queryForObject("SELECT city='昆明市' FROM studyflow_user_preferences WHERE user_id=101", Boolean.class));
    assertTrue(jdbc.queryForObject("SELECT city='Berlin' AND location_source='MANUAL' FROM studyflow_user_preferences WHERE user_id=102", Boolean.class));
    mvc.perform(get("/api/weather/current").header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").value("昆明市"));
    String search = REQUEST_URIS.stream().filter(uri -> uri.getPath().endsWith("/v1/search")).findFirst().orElseThrow().getQuery();
    assertTrue(search.contains("name=昆明&") && search.contains("countryCode=CN"));
    mvc.perform(post("/api/location/manual").header("Authorization", "Bearer " + userOneToken)
        .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\" Paris \"}"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").value("Paris"));
    assertTrue(jdbc.queryForObject("SELECT country IS NULL AND country_code IS NULL AND province IS NULL AND city_code IS NULL FROM studyflow_user_preferences WHERE user_id=101", Boolean.class));
  }

  @Test
  void incompleteMapResultDoesNotOverwriteSavedCity() throws Exception {
    jdbc.update("INSERT INTO studyflow_user_preferences(user_id,city,location_source) VALUES (101,'Berlin','MANUAL')");
    EMPTY_CITY.set(true);
    mvc.perform(post("/api/location/reverse-geocode/save").header("Authorization", "Bearer " + userOneToken)
        .contentType(MediaType.APPLICATION_JSON).content("{\"latitude\":1,\"longitude\":2}"))
        .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("GEOCODING_UPSTREAM_ERROR"));
    mvc.perform(get("/api/location/current").header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").value("Berlin"));
    mvc.perform(post("/api/location/manual").header("Authorization", "Bearer " + userOneToken)
        .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\"1.02, 2.03\"}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void registeredAccountRecoversCityAfterLogoutAndNewSession() throws Exception {
    String credentials = "{\"username\":\"CityOwner\",\"email\":\"owner@location.test\",\"password\":\"City-Test-89231\"}";
    mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials))
        .andExpect(status().isCreated());
    String token = login(credentials);
    mvc.perform(post("/api/location/manual").header("Authorization", token)
        .contentType(MediaType.APPLICATION_JSON).content("{\"city\":\"Berlin\"}")).andExpect(status().isOk());
    assertTrue(jdbc.queryForObject("SELECT user_id BETWEEN 100000000 AND 999999999 FROM studyflow_user_preferences WHERE city='Berlin'", Boolean.class));
    mvc.perform(post("/api/auth/logout").header("Authorization", token)).andExpect(status().isNoContent());
    mvc.perform(get("/api/location/current").header("Authorization", token)).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/location/current").header("Authorization", login(credentials)))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").value("Berlin"));
    mvc.perform(get("/api/location/current").header("Authorization", "Bearer " + userTwoToken))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.city").isEmpty());
  }

  @Test void browserSlotSurvivesReloginAndRevokesOtherSessions() throws Exception {
    String credentials = "{\"username\":\"DeviceOwner\",\"email\":\"device@location.test\",\"password\":\"City-Test-89231\"}";
    mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(credentials)).andExpect(status().isCreated());
    String browser=credentials.replace("}",",\"deviceId\":\""+java.util.UUID.randomUUID()+"\"}");
    String path="/api/users/me/sessions";
    String previous=login(browser),current=previous;
    String device=sessionRows(path,current).get(0).path("id").asText();
    for(int i=1;i<10;i++) current=login(browser);
    mvc.perform(get(path).header("Authorization",previous)).andExpect(status().isUnauthorized());
    for(int i=0;i<3;i++){
      var rows=sessionRows(path,current);
      assertEquals(1,rows.size());
      assertEquals(device,rows.get(0).path("id").asText());
      assertTrue(rows.get(0).path("current").asBoolean());
    }
    mvc.perform(post("/api/auth/logout").header("Authorization",current)).andExpect(status().isNoContent());
    mvc.perform(get(path).header("Authorization",current)).andExpect(status().isUnauthorized());
    current=login(browser);
    long userId=jdbc.queryForObject("SELECT id FROM studyflow_users WHERE email='device@location.test'",Long.class);
    assertEquals(device,sessionRows(path,current).get(0).path("id").asText());
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_login_devices WHERE user_id=?",Integer.class,userId));
    assertEquals(11,jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_user_sessions WHERE user_id=?",Integer.class,userId));
    assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_user_sessions WHERE user_id=? AND revoked_at IS NULL",Integer.class,userId));
    var delete=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path+"/"+device);
    mvc.perform(delete.header("Authorization",current)).andExpect(status().isBadRequest());
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path+"/"+device)
        .header("Authorization","Bearer "+userTwoToken)).andExpect(status().isNotFound());
    String otherBrowser=credentials.replace("}",",\"deviceId\":\""+java.util.UUID.randomUUID()+"\"}");
    String other=login(otherBrowser);
    var rows=sessionRows(path,current);
    assertEquals(2,rows.size());
    String otherDevice=(rows.get(0).path("current").asBoolean()?rows.get(1):rows.get(0)).path("id").asText();
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path+"/"+otherDevice)
        .header("Authorization",current)).andExpect(status().is2xxSuccessful());
    mvc.perform(get(path).header("Authorization",other)).andExpect(status().isUnauthorized());
    other=login(otherBrowser);
    String legacy=java.util.UUID.randomUUID().toString().replace("-","").repeat(2);
    jdbc.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?, 'device@location.test',?)",
        legacy,java.sql.Timestamp.from(java.time.Instant.now().plusSeconds(3600)));
    mvc.perform(get(path).header("Authorization","Bearer "+legacy)).andExpect(status().isOk());
    mvc.perform(get(path).header("Authorization",current)).andExpect(jsonPath("$.data.length()").value(2));
    mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(path+"/others").header("Authorization",current)).andExpect(status().is2xxSuccessful());
    mvc.perform(get(path).header("Authorization",other)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).header("Authorization","Bearer "+legacy)).andExpect(status().isUnauthorized());
    mvc.perform(get(path).header("Authorization",current)).andExpect(jsonPath("$.data.length()").value(1));
  }

  private com.fasterxml.jackson.databind.JsonNode sessionRows(String path,String bearer) throws Exception {
    return JSON.readTree(mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isOk())
        .andReturn().getResponse().getContentAsByteArray()).path("data");
  }

  private String login(String credentials) throws Exception {
    byte[] body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
    return "Bearer " + JSON.readTree(body).path("data").path("token").asText();
  }

  @Test
  void manualCityKeepsAccountTimezoneAndGeolocationUpdatesOnlyTheCurrentUser() throws Exception {
    jdbc.update("INSERT INTO studyflow_user_preferences(user_id,timezone) VALUES (101,'Europe/Berlin')");
    mvc.perform(post("/api/location/manual")
            .header("Authorization", "Bearer " + userOneToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"city\":\"Berlin\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("Berlin"))
        .andExpect(jsonPath("$.data.timezone").value("Europe/Berlin"))
        .andExpect(jsonPath("$.data.source").value("MANUAL"));

    mvc.perform(post("/api/location/reverse-geocode/save")
            .header("Authorization", "Bearer " + userTwoToken)
            .header("X-Timezone", "Asia/Shanghai")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"latitude\":25.0389,\"longitude\":102.7183}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("昆明市"));

    assertTrue(jdbc.queryForObject("SELECT city='Berlin' AND timezone='Europe/Berlin' FROM studyflow_user_preferences WHERE user_id=101", Boolean.class));
    assertTrue(jdbc.queryForObject("SELECT city='昆明市' AND location_source='GEOLOCATION' FROM studyflow_user_preferences WHERE user_id=102", Boolean.class));
  }

  @Test
  void provinceDirectMunicipalityAndHongKongUseStableCityNamesAndCodes() throws Exception {
    var municipality = GeocodingClient.class.getDeclaredMethod("normalizeAmapCity", String.class, String.class, String.class);
    municipality.setAccessible(true);
    assertEquals("北京市", municipality.invoke(null, null, "北京市", "朝阳区"));
    assertEquals("香港", municipality.invoke(null, "香港特别行政区", "香港特别行政区", "中西区"));
    var cityCode = GeocodingClient.class.getDeclaredMethod("domesticCityCode", String.class);
    cityCode.setAccessible(true);
    assertEquals("530100", cityCode.invoke(null, "530102"));
    assertEquals("320500", cityCode.invoke(null, "320583"));
    assertEquals("710000", cityCode.invoke(null, "710100"));
  }

  @Test
  void invalidCoordinatesReturnValidationErrorWithoutCallingMap() throws Exception {
    REQUESTS.clear();
    mvc.perform(post("/api/location/reverse-geocode")
            .header("Authorization", "Bearer " + userOneToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"latitude\":91,\"longitude\":102.7}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false));
    assertTrue(REQUESTS.isEmpty());
  }

  @Test
  void previewNeedsAuthenticationAndDoesNotSave() throws Exception {
    String body = "{\"latitude\":25.05,\"longitude\":102.76}";
    mvc.perform(post("/api/location/reverse-geocode").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isUnauthorized());
    mvc.perform(post("/api/location/reverse-geocode").header("Authorization", "Bearer " + userOneToken)
        .header("X-Timezone", "Europe/Paris").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isOk()).andExpect(jsonPath("$.data.timezone").value("Asia/Shanghai"));
    assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_user_preferences", Integer.class));
  }

  @Test
  void weatherUsesSavedCityCachesResultAndNeverFabricatesFallbackData() throws Exception {
    mvc.perform(post("/api/location/manual")
            .header("Authorization", "Bearer " + userOneToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"city\":\"昆明\"}"))
        .andExpect(status().isOk());

    mvc.perform(get("/api/weather/current").param("unit", "celsius")
            .header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("昆明"))
        .andExpect(jsonPath("$.data.temperature").value(18.6))
        .andExpect(jsonPath("$.data.condition").value("partly-cloudy"))
        .andExpect(jsonPath("$.data.temperatureMax").value(22.3))
        .andExpect(jsonPath("$.data.temperatureMin").value(11.2))
        .andExpect(jsonPath("$.data.updatedAt").isString());
    int requestsAfterFirst = REQUESTS.size();
    mvc.perform(get("/api/weather/current").param("unit", "celsius")
            .header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk());
    assertEquals(requestsAfterFirst, REQUESTS.size(), "weather cache must prevent repeated third-party calls");

    mvc.perform(post("/api/location/manual")
            .header("Authorization", "Bearer " + userTwoToken)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"city\":\"OfflineCity\"}"))
        .andExpect(status().isOk());
    FAIL_FORECAST.set(true);
    mvc.perform(get("/api/weather/current")
            .header("Authorization", "Bearer " + userTwoToken))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.message").value("天气暂不可用"));

    mvc.perform(get("/api/weather/current").header("Authorization", "Bearer " + userOneToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.city").value("昆明"));
  }

  @Test
  void missingMapKeyFailsExplicitlyAndMapboxResolvesOverseasCity() throws Exception {
    GeocodingClient unconfigured = new GeocodingClient(new GeocodingProperties(
        "amap", "", "http://127.0.0.1:1", "", "http://127.0.0.1:1",
        Duration.ofSeconds(1), Duration.ofSeconds(1), 10, 1, 1), JSON);
    ApiException missing = assertThrows(ApiException.class,
        () -> unconfigured.reverse(new java.math.BigDecimal("48.8566"), new java.math.BigDecimal("2.3522"), "Europe/Paris"));
    assertEquals("MAP_NOT_CONFIGURED", missing.code());

    String base = "http://127.0.0.1:" + UPSTREAM.getLocalPort();
    GeocodingClient client = new GeocodingClient(new GeocodingProperties(
        "mapbox", "", "http://127.0.0.1:1", "test-token", base,
        Duration.ofSeconds(1), Duration.ofSeconds(1), 10, 1, 1), JSON);
    var result = client.reverse(new java.math.BigDecimal("48.8566"), new java.math.BigDecimal("2.3522"), "Europe/Paris");
    assertEquals("法国", result.country());
    assertEquals("FR", result.countryCode());
    assertEquals("巴黎", result.city());
    assertEquals("Europe/Paris", result.timezone());
    assertTrue(REQUEST_URIS.stream().anyMatch(uri -> uri.getQuery().contains("permanent=true")));

    var tokyo = client.reverse(new java.math.BigDecimal("48.8566"), new java.math.BigDecimal("2.3522"), "Asia/Tokyo");
    assertEquals("Asia/Tokyo", tokyo.timezone(), "cached city result must not leak another account's timezone");
  }

  private String token(String email) {
    String token = (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    jdbc.update("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES (?,?,?)",
        token, email, Timestamp.from(Instant.now().plusSeconds(3600)));
    return token;
  }

  private static void acceptConnections(ServerSocket server) {
    while (!server.isClosed()) {
      try {
        Socket socket = server.accept();
        UPSTREAM_EXECUTOR.execute(() -> handle(socket));
      } catch (IOException e) {
        if (!server.isClosed()) throw new RuntimeException("Fixture accept failed", e);
      }
    }
  }

  private static void handle(Socket socket) {
    try (socket) {
      BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
      String requestLine = reader.readLine();
      if (requestLine == null) return;
      String header;
      while ((header = reader.readLine()) != null && !header.isEmpty()) {
        // Consume request headers until the empty line.
      }
      String target = requestLine.split(" ")[1];
      respond(socket, URI.create(target));
    } catch (Exception e) {
      throw new RuntimeException("Fixture request failed", e);
    }
  }

  private static void respond(Socket socket, URI uri) throws IOException {
    String path = uri.getPath();
    String query = uri.getRawQuery() == null ? "" : uri.getRawQuery();
    REQUESTS.add(path);
    REQUEST_URIS.add(uri);
    if (path.endsWith("/v3/assistant/coordinate/convert")) {
      send(socket, "{\"status\":\"1\",\"info\":\"OK\",\"locations\":\"102.720214,25.040480\"}", 200);
    } else if (path.endsWith("/v3/geocode/regeo") && EMPTY_CITY.get()) {
      send(socket, "{\"status\":\"1\",\"regeocode\":{\"addressComponent\":{\"province\":\"云南省\",\"adcode\":[],\"city\":[]}}}", 200);
    } else if (path.endsWith("/v3/geocode/regeo")) {
      send(socket, "{\"status\":\"1\",\"info\":\"OK\",\"regeocode\":{\"addressComponent\":{"
          + "\"country\":\"中国\",\"province\":\"云南省\",\"city\":\"昆明市\",\"district\":\"五华区\",\"adcode\":\"530102\"}}}", 200);
    } else if (path.endsWith("/search/geocode/v6/reverse")) {
      send(socket, "{\"features\":[{\"id\":\"place.paris\",\"properties\":{\"feature_type\":\"place\",\"name\":\"巴黎\",\"mapbox_id\":\"place.paris\","
          + "\"context\":{\"country\":{\"name\":\"法国\",\"country_code\":\"FR\"},\"region\":{\"name\":\"法兰西岛大区\",\"mapbox_id\":\"region.idf\"},"
          + "\"place\":{\"name\":\"巴黎\",\"mapbox_id\":\"place.paris\"}}}}]}", 200);
    } else if (path.endsWith("/v1/search")) {
      String name = query.contains("OfflineCity") ? "OfflineCity" : "昆明市";
      send(socket, "{\"results\":[{\"name\":\"" + name + "\",\"feature_code\":\"PPLA\",\"country_code\":\"CN\",\"admin1\":\"云南\",\"latitude\":25.0389,\"longitude\":102.7183}]}", 200);
    } else if (path.endsWith("/v1/forecast")) {
      if (FAIL_FORECAST.get() && query.contains("102.7183")) {
        send(socket, "{\"error\":true};", 503);
      } else {
        send(socket, "{\"timezone\":\"Asia/Shanghai\",\"current\":{\"time\":" + Instant.now().getEpochSecond() + ","
            + "\"temperature_2m\":18.6,\"weather_code\":2,\"is_day\":1},\"daily\":{\"temperature_2m_max\":[22.3],"
            + "\"temperature_2m_min\":[11.2]}}", 200);
      }
    } else {
      send(socket, "{}", 404);
    }
  }

  private static void send(Socket socket, String body, int status) throws IOException {
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    String headers = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Error") + "\r\n"
        + "Content-Type: application/json; charset=utf-8\r\n"
        + "Content-Length: " + bytes.length + "\r\n"
        + "Connection: close\r\n\r\n";
    socket.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));
    socket.getOutputStream().write(bytes);
    socket.getOutputStream().flush();
  }
}
