package com.studyflow.location.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record ReverseGeocodingDTO(
    @NotNull
    @DecimalMin(value = "-90.0", inclusive = true, message = "纬度范围不正确")
    @DecimalMax(value = "90.0", inclusive = true, message = "纬度范围不正确")
    @Digits(integer = 3, fraction = 12, message = "纬度格式不正确")
    BigDecimal latitude,
    @NotNull
    @DecimalMin(value = "-180.0", inclusive = true, message = "经度范围不正确")
    @DecimalMax(value = "180.0", inclusive = true, message = "经度范围不正确")
    @Digits(integer = 3, fraction = 12, message = "经度格式不正确")
    BigDecimal longitude) {
  @Override public String toString() { return "ReverseGeocodingDTO[redacted]"; }
}
