package com.studyflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.location.client.GeocodingClient;
import com.studyflow.location.config.GeocodingProperties;
import com.studyflow.location.dto.ReverseGeocodingDTO;
import com.studyflow.location.entity.UserLocationPreference;
import com.studyflow.user.UserProfileService;
import com.studyflow.model.service.SecretCipher;
import com.studyflow.location.service.LocationService;
import com.studyflow.location.service.impl.LocationServiceImpl;
import com.studyflow.weather.client.OpenMeteoClient;
import com.studyflow.weather.service.impl.WeatherServiceImpl;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LocationWeatherUnitTest {
  private static final ObjectMapper JSON = new ObjectMapper();

  @Test
  void domesticCodeKeepsPrefectureLevelCityInsteadOfProvinceCapital() throws Exception {
    var method = GeocodingClient.class.getDeclaredMethod("domesticCityCode", String.class);
    method.setAccessible(true);

    assertEquals("530100", method.invoke(null, "530102"));
    assertEquals("320500", method.invoke(null, "320583"), "Suzhou must not be changed to Nanjing");
    assertEquals("710000", method.invoke(null, "710100"));
    assertEquals("810000", method.invoke(null, "810001"));
    assertEquals("820000", method.invoke(null, "820001"));
    assertEquals("110000", method.invoke(null, "110105"));
    assertEquals("500000", method.invoke(null, "500231"));
    assertEquals("429004", method.invoke(null, "429004"));
  }

  @Test
  void specialAdministrativeNamesAreStandardized() throws Exception {
    var method = GeocodingClient.class.getDeclaredMethod(
        "normalizeAmapCity", String.class, String.class, String.class);
    method.setAccessible(true);

    assertEquals("北京市", method.invoke(null, null, "北京市", "朝阳区"));
    assertEquals("上海市", method.invoke(null, "", "上海市", "浦东新区"));
    assertEquals("香港", method.invoke(null, "香港特别行政区", "香港特别行政区", "中西区"));
    assertEquals("澳门", method.invoke(null, "澳门特别行政区", "澳门特别行政区", "花地玛堂区"));
  }

  @Test
  void coordinateConversionOnlyChangesMainlandCoordinates() throws Exception {
    var method = GeocodingClient.class.getDeclaredMethod(
        "wgs84ToGcj02", BigDecimal.class, BigDecimal.class);
    method.setAccessible(true);

    BigDecimal[] converted = (BigDecimal[]) method.invoke(
        null, new BigDecimal("25.0389"), new BigDecimal("102.7183"));
    assertTrue(converted[0].subtract(new BigDecimal("25.0389")).abs().compareTo(new BigDecimal("0.02")) < 0);
    assertTrue(converted[1].subtract(new BigDecimal("102.7183")).abs().compareTo(new BigDecimal("0.02")) < 0);
    assertFalse(converted[0].compareTo(new BigDecimal("25.0389")) == 0);
    assertFalse(converted[1].compareTo(new BigDecimal("102.7183")) == 0);

    BigDecimal[] overseas = (BigDecimal[]) method.invoke(
        null, new BigDecimal("48.8566"), new BigDecimal("2.3522"));
    assertEquals(new BigDecimal("48.8566"), overseas[0]);
    assertEquals(new BigDecimal("2.3522"), overseas[1]);
  }

  @Test
  void geocodingCacheSeparatesAccountsTimezoneAndRejectsMissingCredentials() {
    assertFalse(GeocodingClient.cacheKey(
        "mapbox", new BigDecimal("48.8566"), new BigDecimal("2.3522"), "Europe/Paris")
        .equals(GeocodingClient.cacheKey(
            "mapbox", new BigDecimal("48.8566"), new BigDecimal("2.3522"), "Asia/Tokyo")));
    GeocodingClient unconfigured = new GeocodingClient(new GeocodingProperties(
        "amap", "", "http://127.0.0.1:1", "", "http://127.0.0.1:1",
        Duration.ofSeconds(1), Duration.ofSeconds(1), 10, 30, 30), JSON);
    assertFalse(unconfigured.configured());
    ApiException missing = assertThrows(ApiException.class,
        () -> unconfigured.reverse(new BigDecimal("25.0389"), new BigDecimal("102.7183"), "Asia/Shanghai"));
    assertEquals("MAP_NOT_CONFIGURED", missing.code());
  }

  @Test
  void serviceSavesCityOnlyAndLeavesExistingTimezoneForManualUpdate() {
    UserProfileService profiles = mock(UserProfileService.class);
    GeocodingClient geocoding = mock(GeocodingClient.class);
    UserLocationPreference existing = new UserLocationPreference();
    existing.setUserId(101L);
    existing.setTimezone("Europe/Berlin");
    when(profiles.saveLocation(org.mockito.ArgumentMatchers.eq(101L), any())).thenAnswer(call -> {
      com.studyflow.location.vo.LocationVO change = call.getArgument(1);
      assertEquals(null, change.timezone());
      existing.setCity(change.city());
      existing.setLocationSource(change.source().name());
      existing.setLocationUpdatedAt(Instant.now());
      return existing;
    });

    LocationServiceImpl service = new LocationServiceImpl(geocoding, profiles, mock(SecretCipher.class));
    var result = service.saveManual(101L, new com.studyflow.location.dto.ManualLocationDTO("Berlin"));

    assertEquals("Berlin", result.city());
    assertEquals("MANUAL", result.source().name());
    assertEquals("Europe/Berlin", result.timezone());
    assertTrue(result.locationUpdatedAt() != null);
    assertFalse(result.country() != null);
    assertEquals(existing.getCountryCode(), null);
  }

  @Test
  void reverseGeocodeRejectsMissingCityInsteadOfUsingDefault() {
    GeocodingClient geocoding = mock(GeocodingClient.class);
    when(geocoding.reverse(any(), any(), any())).thenReturn(
        new com.studyflow.location.vo.LocationVO(null, null, null, " ", null, "Asia/Shanghai", null, null));
    LocationServiceImpl service = new LocationServiceImpl(geocoding, mock(UserProfileService.class), mock(SecretCipher.class));

    ApiException error = assertThrows(ApiException.class,
        () -> service.reverseGeocode(101L,
            new ReverseGeocodingDTO(new BigDecimal("25.0389"), new BigDecimal("102.7183")),
            () -> "Asia/Shanghai"));
    assertEquals("GEOCODING_UPSTREAM_ERROR", error.code());
  }

  @Test
  void weatherServiceUsesOnlyTheSavedAccountCityAndNeverFabricatesData() {
    LocationService locations = mock(LocationService.class);
    var location = new com.studyflow.location.vo.LocationVO("中国", "CN", "云南省", "昆明市", "530100",
            "Asia/Shanghai", com.studyflow.location.enums.LocationSource.GEOLOCATION, Instant.now());
    when(locations.current(101L)).thenReturn(java.util.Optional.of(location));
    OpenMeteoClient client = mock(OpenMeteoClient.class);
    when(client.current(location, "celsius")).thenReturn(
        new com.studyflow.weather.vo.CurrentWeatherVO("昆明市", 18.6, "partly-cloudy", "多云", true,
            Instant.now(), 22.3, 11.2, "celsius", Instant.now()));

    WeatherServiceImpl service = new WeatherServiceImpl(locations, client);
    var weather = service.current(101L, "celsius");
    assertEquals("昆明市", weather.city());
    assertEquals(18.6, weather.temperature());
    assertEquals(22.3, weather.temperatureMax());
    assertEquals(11.2, weather.temperatureMin());

    ApiException missing = assertThrows(ApiException.class,
        () -> service.current(102L, "celsius"));
    assertEquals("INVALID_REQUEST", missing.code());
  }

}
