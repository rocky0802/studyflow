package com.studyflow.model.client;

import com.fasterxml.jackson.databind.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.service.SecretCipher;
import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.*;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

@Component
public class AiHttpTransport {
  @FunctionalInterface public interface BodyHandler<T> { T read(InputStream stream) throws IOException; }
  private final UrlPolicy urls;
  private final SecretCipher cipher;
  private final ObjectMapper json;
  private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(r -> { var t=new Thread(r,"ai-http-deadline");t.setDaemon(true);return t; });
  public AiHttpTransport(UrlPolicy urls, SecretCipher cipher, ObjectMapper json) { this.urls=urls;this.cipher=cipher;this.json=json; }
  public <T> T execute(AiProvider p, String resource, Object body, CallControl control, BodyHandler<T> handler) {
    URI uri=urls.endpoint(p.baseUrl(),resource);
    var manager=PoolingHttpClientConnectionManagerBuilder.create()
        .setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofMilliseconds(Math.min(p.timeoutMs(),10000))).setSocketTimeout(Timeout.ofMilliseconds(p.timeoutMs())).build()).build();
    var request=new HttpUriRequestBase(body==null?"GET":"POST",uri);
    control.bind(request::cancel); control.check();
    request.setHeader("Accept",resource.endsWith("models")?"application/json":"application/json, text/event-stream");
    String secret=cipher.decrypt(p.encryptedKey(),p.userId()+":"+p.id());
    if(!secret.isEmpty()) request.setHeader("Authorization","Bearer "+secret);
    var timedOut=new java.util.concurrent.atomic.AtomicBoolean();
    var deadline=deadlines.schedule(()->{ timedOut.set(true);request.cancel(); },p.timeoutMs(),TimeUnit.MILLISECONDS);
    try (var client=HttpClients.custom().setConnectionManager(manager).disableRedirectHandling().disableAutomaticRetries()
        .setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(5)).setResponseTimeout(Timeout.ofMilliseconds(p.timeoutMs())).build()).build()) {
      if(body!=null) request.setEntity(new StringEntity(json.writeValueAsString(body),ContentType.APPLICATION_JSON));
      return client.execute(request,response->{
        control.recordStatus(response.getCode());
        control.check();
        if(response.getCode()<200 || response.getCode()>=300) throw UpstreamException.http(response.getCode());
        if(response.getEntity()==null) throw new UpstreamException(response.getCode(),"EMPTY_RESPONSE","上游返回空响应");
        try(var input=response.getEntity().getContent()) { return handler.read(input); }
      });
    } catch (UpstreamException e) { throw e; }
    catch (Exception e) {
      control.check();
      Throwable root=e; while(root.getCause()!=null) root=root.getCause();
      if(timedOut.get() || root instanceof SocketTimeoutException || e instanceof java.net.http.HttpTimeoutException) throw new UpstreamException(null,"TIMEOUT","模型服务连接或读取超时");
      if(root instanceof UnknownHostException) throw new UpstreamException(null,"DNS_FAILURE","模型服务域名解析失败");
      throw new UpstreamException(null,"NETWORK_ERROR","模型服务网络连接异常或响应格式无效");
    } finally { deadline.cancel(false); control.bind(()->{}); }
  }
  public JsonNode readJson(InputStream input) throws IOException {
    byte[] bytes=input.readNBytes(8*1024*1024+1);
    if(bytes.length>8*1024*1024) throw new IOException("Response too large");
    return json.readTree(new String(bytes,StandardCharsets.UTF_8));
  }
  public JsonNode parse(String data) {
    try { return json.readTree(data); } catch(IOException e) { throw new UpstreamException(null,"INVALID_RESPONSE","上游返回无效 JSON 事件"); }
  }
  @PreDestroy public void close() { deadlines.shutdownNow(); }
}
