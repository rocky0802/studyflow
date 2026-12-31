package com.studyflow.model.client;

import com.studyflow.common.ApiException;
import com.studyflow.model.resolver.EndpointResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.net.*;
import java.util.*;

@Component
public class UrlPolicy {
  private final Set<String> providers, downloads;
  @Value("${studyflow.search.allowed-origins:}") private Set<String> searchOrigins=Set.of();
  public UrlPolicy(@Value("${studyflow.ai.allowed-origins:}") Set<String> providers,
      @Value("${studyflow.ai.image-download-origins:}") Set<String> downloads) {
    this.providers=providers; this.downloads=downloads;
  }
  private URI checked(String value, boolean download) {
    URI uri;
    try { uri=URI.create(value); } catch(IllegalArgumentException ex) { throw ApiException.invalid("地址格式错误"); }
    if(uri.getHost()==null || !Set.of("http","https").contains(uri.getScheme()) || uri.getRawUserInfo()!=null ||
        uri.getFragment()!=null || (!download && (uri.getRawQuery()!=null || !uri.getRawPath().matches("[/A-Za-z0-9_-]*"))))
      throw ApiException.invalid("模型地址不合法");
    String origin=uri.getScheme()+"://"+uri.getRawAuthority().toLowerCase(Locale.ROOT);
    if(!(download?downloads:providers).contains(origin)) throw new ApiException(403,"ORIGIN_DENIED",
        download?"图片来源未加入 AI_IMAGE_DOWNLOAD_ORIGINS":"供应商来源未加入 AI_ALLOWED_ORIGINS");
    String host=uri.getHost();
    if(host.matches("[0-9.]+") || host.contains(":")) {
      try {
        var ip=resolve(host)[0];
        if(uri.getScheme().equals("http") && !ip.isSiteLocalAddress() && !ip.isLoopbackAddress()) throw ApiException.invalid("公网模型服务需要 HTTPS");
      } catch(UnknownHostException e) { throw ApiException.invalid("模型地址不可用",e); }
    } else if(!uri.getScheme().equals("https")) throw ApiException.invalid("域名地址需要 HTTPS，内网 HTTP 请配置明确的私网 IP");
    return uri;
  }
  public URI validate(String value) { return checked(value,false); }
  public URI download(String value) { return checked(value,true); }
  public URI endpoint(String base,String resource) { return EndpointResolver.resolve(validate(base),resource); }

  public URI searchBase(String value,String configuredBase) {
    URI uri;
    try { uri=URI.create(value); } catch(IllegalArgumentException ex) { throw ApiException.invalid("搜索地址格式错误"); }
    String host=uri.getHost();
    if(host==null || !Set.of("http","https").contains(uri.getScheme()) || uri.getRawUserInfo()!=null ||
        uri.getRawQuery()!=null || uri.getRawFragment()!=null || !uri.getRawPath().matches("[/A-Za-z0-9_-]*"))
      throw ApiException.invalid("搜索地址不合法");
    String origin=uri.getScheme()+"://"+uri.getRawAuthority().toLowerCase(Locale.ROOT);
    boolean pinned=value.equals(configuredBase), allowlisted=searchOrigins.contains(origin);
    if(!pinned&&!allowlisted)throw new ApiException(403,"SEARCH_ORIGIN_DENIED","搜索地址未加入管理员白名单");
    if(isLiteral(host)) {
      try {
        var ip=resolveSearch(host,true,pinned)[0];
        if("http".equals(uri.getScheme())&&!isPrivate(ip)&&!ip.isLoopbackAddress())throw ApiException.invalid("公网搜索服务需要 HTTPS");
      } catch(UnknownHostException e){throw ApiException.invalid("搜索目标地址不可用",e);}
    } else if(!"https".equals(uri.getScheme()))throw ApiException.invalid("内网 HTTP 搜索服务必须配置明确的私网 IP");
    return uri;
  }

  private static boolean isLiteral(String host){return host.matches("[0-9]+(?:\\.[0-9]+){3}")||host.contains(":");}

  private static boolean isPrivate(InetAddress ip){
    byte[] bytes=ip.getAddress();
    return ip.isSiteLocalAddress() || (bytes.length==16 && (bytes[0]&0xfe)==0xfc) ||
        (bytes.length==4 && bytes[0]==100 && (bytes[1]&0xc0)==0x40);
  }

  InetAddress[] resolveSearch(String host,boolean allowLiteralPrivate,boolean allowPinnedLoopback) throws UnknownHostException {
    var addresses=resolve(host);
    for(var ip:addresses){
      byte[] bytes=ip.getAddress();
      if((bytes.length==4&&bytes[0]==0) || (ip.isLoopbackAddress()&&!(allowPinnedLoopback&&isLiteral(host))) ||
          (isPrivate(ip)&&!(allowLiteralPrivate&&isLiteral(host))))throw new UnknownHostException("Restricted search destination");
    }
    return addresses;
  }

  // Check the actual addresses used by HttpClient, not a separate preflight DNS lookup.
  public InetAddress[] resolve(String host) throws UnknownHostException {
    var addresses=InetAddress.getAllByName(host);
    boolean literal=host.matches("[0-9]+(?:\\.[0-9]+){3}") || host.contains(":");
    for(var ip:addresses) {
      if(ip.isAnyLocalAddress() || ip.isLinkLocalAddress() || ip.isMulticastAddress() ||
          (!literal && (ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip instanceof Inet6Address && (ip.getAddress()[0]&0xfe)==0xfc)))
        throw new UnknownHostException("Restricted model destination");
    }
    return addresses;
  }
}
