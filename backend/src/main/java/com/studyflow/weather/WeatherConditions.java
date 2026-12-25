package com.studyflow.weather;

/** Normalizes upstream WMO weather codes into the five conditions understood by the frontend. */
final class WeatherConditions {
  record Normalized(String condition, String description) {}

  private WeatherConditions() {}

  static Normalized fromCode(int code) {
    return switch (code) {
      case 0 -> new Normalized("clear", "晴");
      case 1 -> new Normalized("clear", "少云");
      case 2 -> new Normalized("partly-cloudy", "多云");
      case 3 -> new Normalized("cloudy", "阴");
      case 45, 48 -> new Normalized("cloudy", "雾");
      case 51, 53, 55 -> new Normalized("rain", "毛毛雨");
      case 56, 57 -> new Normalized("rain", "冻毛毛雨");
      case 61 -> new Normalized("rain", "小雨");
      case 63 -> new Normalized("rain", "中雨");
      case 65 -> new Normalized("rain", "大雨");
      case 66, 67 -> new Normalized("rain", "冻雨");
      case 71 -> new Normalized("snow", "小雪");
      case 73 -> new Normalized("snow", "中雪");
      case 75 -> new Normalized("snow", "大雪");
      case 77 -> new Normalized("snow", "雪粒");
      case 80 -> new Normalized("rain", "阵雨");
      case 81 -> new Normalized("rain", "强阵雨");
      case 82 -> new Normalized("rain", "暴雨");
      case 85 -> new Normalized("snow", "阵雪");
      case 86 -> new Normalized("snow", "强阵雪");
      case 95 -> new Normalized("rain", "雷阵雨");
      case 96, 99 -> new Normalized("rain", "雷阵雨伴冰雹");
      default -> new Normalized("cloudy", "阴");
    };
  }
}
