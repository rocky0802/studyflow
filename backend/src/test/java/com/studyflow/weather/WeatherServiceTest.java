package com.studyflow.weather;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WeatherServiceTest {
  @Test
  void disabledOrUnconfiguredServiceReturns503() {
    WeatherProperties disabled = new WeatherProperties();
    disabled.setGeocodingBaseUrl("https://geo.example.test");
    disabled.setForecastBaseUrl("https://forecast.example.test");
    disabled.setReverseBaseUrl("https://reverse.example.test");
    disabled.setEnabled(false);
    ApiException disabledError = assertThrows(ApiException.class,
        () -> new WeatherService(disabled, new ObjectMapper()).current(1L, "杭州", "celsius", null, null));
    assertEquals(503, disabledError.status());
    assertEquals("WEATHER_NOT_CONFIGURED", disabledError.code());

    WeatherProperties missingUrls = new WeatherProperties();
    ApiException missingError = assertThrows(ApiException.class,
        () -> new WeatherService(missingUrls, new ObjectMapper()).current(1L, "杭州", "celsius", null, null));
    assertEquals(503, missingError.status());
    assertEquals("WEATHER_NOT_CONFIGURED", missingError.code());

    WeatherProperties badProvider = new WeatherProperties();
    badProvider.setProvider("unknown-provider");
    badProvider.setGeocodingBaseUrl("https://geo.example.test");
    badProvider.setForecastBaseUrl("https://forecast.example.test");
    badProvider.setReverseBaseUrl("https://reverse.example.test");
    ApiException providerError = assertThrows(ApiException.class,
        () -> new WeatherService(badProvider, new ObjectMapper()).current(1L, "杭州", "celsius", null, null));
    assertEquals(503, providerError.status());
    assertEquals("WEATHER_NOT_CONFIGURED", providerError.code());
  }

  @Test
  void parsesProvinceHintsFromReusableLabels() {
    WeatherService.ParsedCity withProvince = WeatherService.parseCityQuery(" 杭州市（浙江省） ");
    assertEquals("杭州", withProvince.name());
    assertEquals("浙江", withProvince.province());

    WeatherService.ParsedCity asciiParens = WeatherService.parseCityQuery("杭州(浙江)");
    assertEquals("杭州", asciiParens.name());
    assertEquals("浙江", asciiParens.province());

    WeatherService.ParsedCity plain = WeatherService.parseCityQuery("杭州");
    assertEquals("杭州", plain.name());
    assertEquals("", plain.province());

    assertEquals("广西", WeatherService.normalizeProvince("广西壮族自治区"));
    assertEquals("内蒙古", WeatherService.normalizeProvince("内蒙古自治区"));
    assertEquals("北京", WeatherService.normalizeProvince("北京市"));
    assertEquals("浙江", WeatherService.normalizeProvince("浙江省"));
  }

  @Test
  void mapsWmoCodesToFrontendConditions() {
    assertEquals("clear", WeatherConditions.fromCode(0).condition());
    assertEquals("clear", WeatherConditions.fromCode(1).condition());
    assertEquals("partly-cloudy", WeatherConditions.fromCode(2).condition());
    assertEquals("cloudy", WeatherConditions.fromCode(3).condition());
    assertEquals("cloudy", WeatherConditions.fromCode(45).condition());
    assertEquals("rain", WeatherConditions.fromCode(51).condition());
    assertEquals("rain", WeatherConditions.fromCode(61).condition());
    assertEquals("rain", WeatherConditions.fromCode(80).condition());
    assertEquals("rain", WeatherConditions.fromCode(95).condition());
    assertEquals("snow", WeatherConditions.fromCode(71).condition());
    assertEquals("snow", WeatherConditions.fromCode(86).condition());
    assertEquals("cloudy", WeatherConditions.fromCode(123).condition());
    assertEquals("多云", WeatherConditions.fromCode(2).description());
  }
}
