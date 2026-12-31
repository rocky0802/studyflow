package com.studyflow.location.vo;

import com.studyflow.location.enums.LocationSource;
import java.time.Instant;

public record LocationVO(
    String country,
    String countryCode,
    String province,
    String city,
    String cityCode,
    String timezone,
    LocationSource source,
    Instant locationUpdatedAt) {
  public static LocationVO empty() {
    return new LocationVO(null, null, null, null, null, null, null, null);
  }

  public LocationVO withSource(LocationSource value) {
    return new LocationVO(country, countryCode, province, city, cityCode, timezone, value, locationUpdatedAt);
  }
}
