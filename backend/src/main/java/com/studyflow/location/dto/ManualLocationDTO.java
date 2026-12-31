package com.studyflow.location.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ManualLocationDTO(
    @NotBlank(message = "请输入城市名称")
    @Size(max = 120, message = "城市名称不能超过 120 个字符")
    @Pattern(regexp = "^[^\\p{Cntrl}]+$", message = "城市名称包含无效字符")
    String city) {
}
