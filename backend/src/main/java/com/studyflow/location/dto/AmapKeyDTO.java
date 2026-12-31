package com.studyflow.location.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AmapKeyDTO(
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{16,128}") String key) {
  @Override public String toString() { return "AmapKeyDTO[redacted]"; }
}
