package com.studyflow.common;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class BusinessTime {
  public static final String ZONE_ID = "Asia/Shanghai";
  public static final ZoneId ZONE = ZoneId.of(ZONE_ID);
  public static final String LABEL = "北京时间（UTC+8）";
  private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  public static String display(ZonedDateTime value) {
    return (ZONE.equals(value.getZone()) ? LABEL : value.getZone().getId()) + " " + CLOCK.format(value);
  }

  private BusinessTime() {}
}
