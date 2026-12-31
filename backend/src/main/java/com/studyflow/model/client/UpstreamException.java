package com.studyflow.model.client;

import com.studyflow.common.ApiException;

public class UpstreamException extends ApiException {
  private final Integer upstreamStatus;
  public UpstreamException(Integer status,String type,String message,Throwable cause) { super(status!=null&&status==429?429:502,type,message,cause);upstreamStatus=status; }
  public UpstreamException(Integer status, String type, String message) { super(status != null && status==429 ? 429 : 502, type, message); upstreamStatus=status; }
  public Integer upstreamStatus() { return upstreamStatus; }
  public static UpstreamException http(int status) {
    String message = switch(status) {
      case 400,422 -> "上游拒绝请求格式或参数，请检查模型协议和参数";
      case 401 -> "上游认证失败，请更新 API Key";
      case 402 -> "上游可用额度不足";
      case 403 -> "上游权限不足";
      case 404 -> "模型或接口不存在，或上游不支持该协议";
      case 429 -> "上游请求限流或可用额度不足";
      case 500 -> "上游模型服务内部异常";
      case 502,503,504 -> "上游模型服务暂不可用";
      default -> "上游模型服务返回异常状态";
    };
    return new UpstreamException(status,"UPSTREAM_HTTP_"+status,message);
  }
}
