package com.studyflow.auth;

import com.studyflow.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

public final class AccountValidation {
  private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Cf}]");

  private AccountValidation() {}

  public static String username(String input) {
    String value = input == null ? "" : input.strip();
    int length = value.codePointCount(0, value.length());
    if (length < 2 || length > 20 || CONTROL.matcher(value).find()) {
      throw ApiException.invalid("用户名需要为 2～20 个字符，不能包含控制字符");
    }
    return value;
  }

  public static void newPassword(String value) {
    if (value == null || value.length() < 8 || value.getBytes(StandardCharsets.UTF_8).length > 72) {
      throw ApiException.invalid("密码至少需要 8 个字符，UTF-8 编码后不得超过 72 字节");
    }
  }
}
