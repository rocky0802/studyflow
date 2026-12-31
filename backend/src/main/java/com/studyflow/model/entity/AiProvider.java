package com.studyflow.model.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Instant;

public record AiProvider(String id, long userId, String name, String providerType, String baseUrl,
    @JsonIgnore String encryptedKey, String endpointType, boolean enabled, int timeoutMs, Instant createdAt, Instant updatedAt,
    java.util.Map<String,String> defaultHeaders, String endpointOverride, RequestSettings requestSettings) {
  public AiProvider(String id,long userId,String name,String providerType,String baseUrl,String encryptedKey,
      String endpointType,boolean enabled,int timeoutMs,Instant createdAt,Instant updatedAt,
      java.util.Map<String,String> defaultHeaders,String endpointOverride) {
    this(id,userId,name,providerType,baseUrl,encryptedKey,endpointType,enabled,timeoutMs,createdAt,updatedAt,
        defaultHeaders,endpointOverride,RequestSettings.defaults());
  }
  public AiProvider route(String protocol,int timeout,String override) {
    return new AiProvider(id,userId,name,providerType,baseUrl,encryptedKey,protocol,enabled,timeout,createdAt,updatedAt,defaultHeaders,override,requestSettings);
  }
  public record RequestSettings(int testTimeoutMs,int testMaxRetries,int testTotalTimeoutMs,
      int textFirstTokenTimeoutMs,int reasoningFirstTokenTimeoutMs,int streamIdleTimeoutMs,
      int textTotalTimeoutMs,int imageTotalTimeoutMs,int generationMaxRetries,
      int retryInitialDelayMs,int retryMaxDelayMs) {
    public static RequestSettings defaults(){return new RequestSettings(30000,2,100000,120000,180000,120000,600000,300000,0,1000,10000);}
    public RequestSettings validated(){
      if(testTimeoutMs<1000||testTimeoutMs>180000||testMaxRetries<0||testMaxRetries>5||testTotalTimeoutMs<1000||testTotalTimeoutMs>600000||
          textFirstTokenTimeoutMs<1000||textFirstTokenTimeoutMs>600000||reasoningFirstTokenTimeoutMs<1000||reasoningFirstTokenTimeoutMs>600000||
          streamIdleTimeoutMs<1000||streamIdleTimeoutMs>600000||textTotalTimeoutMs<1000||textTotalTimeoutMs>1800000||
          imageTotalTimeoutMs<1000||imageTotalTimeoutMs>1800000||generationMaxRetries<0||generationMaxRetries>3||
          retryInitialDelayMs<100||retryInitialDelayMs>30000||retryMaxDelayMs<retryInitialDelayMs||retryMaxDelayMs>120000)
        throw com.studyflow.common.ApiException.invalid("高级请求配置超出允许范围");
      return this;
    }
  }
}
