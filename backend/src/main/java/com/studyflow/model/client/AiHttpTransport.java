package com.studyflow.model.client;

import com.studyflow.notification.event.*;

import com.fasterxml.jackson.databind.*;
import com.studyflow.model.entity.AiProvider;
import com.studyflow.model.service.SecretCipher;
import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.*;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import com.studyflow.common.ApiException;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.Map;
import org.apache.hc.core5.net.URIBuilder;

@Component
public class AiHttpTransport {
  @org.springframework.beans.factory.annotation.Autowired private org.springframework.context.ApplicationEventPublisher publisher;
  private record Health(int failures,long last,NoticeKind alert) {}
  private final ConcurrentMap<String,Health> outages=new ConcurrentHashMap<>();
  private void health(AiProvider p,UpstreamException error) {
    if(publisher==null) return;
    String key=p.userId()+":"+p.id();long now=System.currentTimeMillis();
    if(error==null) {
      var old=outages.remove(key);
      if(old!=null&&old.alert()!=null) publisher.publishEvent(new Notice(p.userId(),NoticeKind.MODEL_UP,p.id(),key+":"+now/600000));
      return;
    }
    var kind=switch(error.code()) {
      case "UPSTREAM_HTTP_401","UPSTREAM_HTTP_403" -> NoticeKind.MODEL_AUTH;
      case "INSUFFICIENT_QUOTA","UPSTREAM_HTTP_402" -> NoticeKind.MODEL_QUOTA;
      case "TIMEOUT","DNS_FAILURE","NETWORK_ERROR","UPSTREAM_HTTP_500","UPSTREAM_HTTP_502","UPSTREAM_HTTP_503","UPSTREAM_HTTP_504" -> NoticeKind.MODEL_DOWN;
      default -> null;
    };
    if(kind==null) return;
    if(outages.size()>512) outages.entrySet().removeIf(e->now-e.getValue().last()>3600000);
    var publish=new java.util.concurrent.atomic.AtomicBoolean();
    outages.compute(key,(k,old)->{
      int failures=old==null||now-old.last()>600000?1:old.failures()+1;
      var previous=old==null?null:old.alert();
      if(kind==NoticeKind.MODEL_DOWN&&failures<3) return new Health(failures,now,previous);
      publish.set(previous!=kind || old.last()/600000!=now/600000);
      return new Health(failures,now,kind);
    });
    if(publish.get()) publisher.publishEvent(new Notice(p.userId(),kind,p.id(),key+":"+now/600000));
  }
  @FunctionalInterface public interface BodyHandler<T> { T read(InputStream stream) throws IOException; }
  private final UrlPolicy urls;
  private final SecretCipher cipher;
  private final ObjectMapper json;
  private final ScheduledExecutorService deadlines = Executors.newSingleThreadScheduledExecutor(r -> { var t=new Thread(r,"ai-http-deadline");t.setDaemon(true);return t; });
  public AiHttpTransport(UrlPolicy urls, SecretCipher cipher, ObjectMapper json) { this.urls=urls;this.cipher=cipher;this.json=json; }
  public <T> T execute(AiProvider p, String resource, Object body, CallControl control, BodyHandler<T> handler) {
    var attempt=control.begin(p,resource,body);
    ScheduledFuture<?> streamWatch=attempt.stream?deadlines.scheduleAtFixedRate(()->{
      try { control.check(); } catch(RuntimeException ignored) { /* The bound request is cancelled by the deadline check. */ }
    },250,250,TimeUnit.MILLISECONDS):null;
    Throwable failure=null;
    try {
      URI uri=urls.endpoint(p.baseUrl(),p.endpointOverride()==null?resource:p.endpointOverride());
      attempt.phase="prepare";
      T result=send(p,uri,body,control,handler,p.timeoutMs());
      if(result instanceof AiModelClient.ChatOutput out)attempt.observe(out.content(),out.reasoning(),out.usage());
      if(result instanceof JsonNode node)attempt.usage(node);
      attempt.phase="health";health(p,null);attempt.phase="received";return result;
    } catch(RuntimeException|Error e) {
      failure=e;if(e instanceof UpstreamException upstream)health(p,upstream);throw e;
    } finally {if(streamWatch!=null)streamWatch.cancel(false);attempt.finish(control.httpStatus(),failure);control.attempt=null;}
  }
  public byte[] download(String url,CallControl control,int limit) {
    return send(null,urls.download(url),null,control,input->{
      byte[] bytes=input.readNBytes(limit+1);
      if(bytes.length>limit) throw new UpstreamException(null,"IMAGE_TOO_LARGE","图片超过大小上限");
      return bytes;
    },15000);
  }
  public String validateSearchBase(String base,String configuredBase){
    return urls.searchBase(base.strip().replaceAll("/+$",""),configuredBase).toString();
  }

  public JsonNode search(AiProvider p,String configuredBase,Object body,Map<String,String> parameters,CallControl control) {
    String base=validateSearchBase(p.baseUrl(),configuredBase);
    var builder=new URIBuilder(URI.create(base+"/search"));
    parameters.forEach(builder::addParameter);
    URI uri;
    try {uri=builder.build();} catch(URISyntaxException ex){throw ApiException.invalid("搜索地址不合法");}
    return send(p,uri,body,control,input->{
      byte[] bytes=input.readNBytes(262145);
      if(bytes.length>262144)throw new UpstreamException(control.httpStatus(),"INVALID_SEARCH_RESPONSE","搜索响应超过大小上限");
      try {return json.readTree(bytes);} catch(com.fasterxml.jackson.core.JsonProcessingException e){
        throw new UpstreamException(control.httpStatus(),"INVALID_SEARCH_RESPONSE","搜索服务未返回有效 JSON",e);
      }
    },p.timeoutMs(),true,base.equals(configuredBase));
  }
  private <T> T send(AiProvider p,URI uri,Object body,CallControl control,BodyHandler<T> handler,int timeout) {
    return send(p,uri,body,control,handler,timeout,false,false);
  }
  private <T> T send(AiProvider p,URI uri,Object body,CallControl control,BodyHandler<T> handler,int timeout,
      boolean search,boolean pinned) {
    String secret=p==null||p.encryptedKey()==null?"":cipher.decrypt(p.encryptedKey(),p.userId()+":"+p.id());
    var manager=PoolingHttpClientConnectionManagerBuilder.create()
        .setDnsResolver(new SystemDefaultDnsResolver() {
          @Override public InetAddress[] resolve(String host) throws UnknownHostException {
            return search?urls.resolveSearch(host,true,pinned):urls.resolve(host);
          }
        }).setDefaultConnectionConfig(ConnectionConfig.custom().setConnectTimeout(Timeout.ofMilliseconds(Math.min(timeout,10000))).setSocketTimeout(Timeout.ofMilliseconds(timeout)).build()).build();
    var request=new HttpUriRequestBase(body==null?"GET":"POST",uri);
    control.bind(request::cancel); control.check();
    request.setHeader("Accept",p==null?"image/png,image/jpeg,image/webp":search||body==null?"application/json":"application/json, text/event-stream");
    if(p!=null) p.defaultHeaders().forEach(request::setHeader);
    if(!secret.isEmpty()) request.setHeader("Authorization","Bearer "+secret);
    var timedOut=new java.util.concurrent.atomic.AtomicBoolean();
    var deadline=deadlines.schedule(()->{ timedOut.set(true);request.cancel(); },timeout,TimeUnit.MILLISECONDS);
    try (var client=HttpClients.custom().setConnectionManager(manager).disableRedirectHandling().disableAutomaticRetries().disableCookieManagement()
        .setDefaultRequestConfig(RequestConfig.custom().setConnectionRequestTimeout(Timeout.ofSeconds(5)).setResponseTimeout(Timeout.ofMilliseconds(timeout)).build()).build()) {
      if(body instanceof HttpEntity multipart) request.setEntity(multipart);
      else if(body!=null) request.setEntity(new StringEntity(json.writeValueAsString(body),ContentType.APPLICATION_JSON));
      if(control.attempt!=null)control.attempt.phase="connect";
      return client.execute(request,response->{
        control.recordStatus(response.getCode());
        var retryAfter=response.getFirstHeader("Retry-After");
        if(retryAfter!=null)control.recordRetryAfter(retryAfter.getValue());
        if(control.attempt!=null){
          control.attempt.phase="http";
          var id=response.getFirstHeader("x-request-id");
          if(id==null)id=response.getFirstHeader("request-id");
          if(id!=null)control.attempt.upstreamId=id.getValue();
        }
        control.check();
        if(response.getCode()<200 || response.getCode()>=300) {
          if(response.getEntity()!=null) {
            try(var input=response.getEntity().getContent()) {
              var root=json.readTree(input.readNBytes(8192));
              if(root!=null) {
                throwIfQuota(root,response.getCode());
                if(response.getCode()==400||response.getCode()==422) {
                  String code=root.path("error").path("code").asText("");
                  if("unsupported_image_input".equals(code)||"vision_not_supported".equals(code)||"image_input_not_supported".equals(code))
                    throw new UpstreamException(response.getCode(),"OCR_IMAGE_UNSUPPORTED","上游明确拒绝图片输入，请选择支持视觉识别的模型");
                }
                if(response.getCode()==400) {
                  String param=root.path("error").path("param").asText("");
                  switch(param) {
                    case "reasoning_effort","reasoning.effort","reasoning","thinking","thinking.type" ->
                        throw new UpstreamException(400,"REASONING_REJECTED","上游拒绝推理参数："+param);
                    case "reasoning.summary","temperature","top_p","max_tokens","max_completion_tokens",
                        "max_output_tokens","tools","tool_choice","stream" ->
                        throw new UpstreamException(400,"UPSTREAM_HTTP_400","上游拒绝请求参数："+param+"，请检查模型设置");
                  }
                }
              }
            } catch(IOException ignored) { /* Never expose the raw upstream error. */ }
          }
          throw UpstreamException.http(response.getCode());
        }
        if(response.getEntity()==null) throw new UpstreamException(response.getCode(),"EMPTY_RESPONSE","上游返回空响应");
        if(control.attempt!=null)control.attempt.phase="response";
        try(var input=response.getEntity().getContent()) { return handler.read(input); }
      });
    } catch (ApiException e) { throw e; }
    catch (Exception e) {
      control.check();
      if(e instanceof RuntimeException runtime&&control.attempt!=null&&"consumer".equals(control.attempt.phase))throw runtime;
      if(e instanceof com.fasterxml.jackson.core.JsonProcessingException)throw new UpstreamException(control.httpStatus(),"INVALID_RESPONSE","模型服务 JSON 格式无效",e);
      Throwable root=e; while(root.getCause()!=null) root=root.getCause();
      if(timedOut.get() || root instanceof SocketTimeoutException || e instanceof java.net.http.HttpTimeoutException) throw new UpstreamException(null,"TIMEOUT","模型服务连接或读取超时",e);
      if(root instanceof UnknownHostException) throw new UpstreamException(null,"DNS_FAILURE","模型服务域名解析失败",e);
      throw new UpstreamException(null,"NETWORK_ERROR","模型服务网络连接异常或响应格式无效",e);
    } finally { deadline.cancel(false); control.bind(()->{}); }
  }
  public static void throwIfQuota(JsonNode root,int status) {
    var error=root.path("error");
    if(status==402 || error.path("code").asText().contains("quota") || error.path("type").asText().contains("quota"))
      throw new UpstreamException(status,"INSUFFICIENT_QUOTA","上游可用额度不足");
  }
  public JsonNode readJson(InputStream input) throws IOException {
    byte[] bytes=input.readNBytes(8*1024*1024+1);
    if(bytes.length>8*1024*1024) throw new IOException("Response too large");
    return json.readTree(new String(bytes,StandardCharsets.UTF_8));
  }
  public JsonNode parse(String data) {
    try { return json.readTree(data); } catch(IOException e) { throw new UpstreamException(null,"INVALID_RESPONSE","上游返回无效 JSON 事件",e); }
  }
  @PreDestroy public void close() { deadlines.shutdownNow(); }
}
