package com.studyflow.common;

public class ApiException extends RuntimeException {
  private final int status;
  private final String code;
  public ApiException(int status, String code, String message) { super(message); this.status = status; this.code = code; }
  public ApiException(int status,String code,String message,Throwable cause){super(message,cause);this.status=status;this.code=code;}
  public int status() { return status; }
  public String code() { return code; }
  public static ApiException missing() { return new ApiException(404, "NOT_FOUND", "记录不存在或无权访问"); }
  public static ApiException invalid(String message) { return new ApiException(400, "INVALID_REQUEST", message); }
  public static ApiException invalid(String message,Throwable cause) { return new ApiException(400, "INVALID_REQUEST", message,cause); }
}
