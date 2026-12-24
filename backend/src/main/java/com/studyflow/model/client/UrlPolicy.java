package com.studyflow.model.client;

import com.studyflow.common.ApiException;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.util.Set;

@Component
public class UrlPolicy {
  public URI validate(String value) {
    try {
      URI uri = URI.create(value);
      if (uri.getHost() == null || !Set.of("http", "https").contains(uri.getScheme().toLowerCase())) {
        throw ApiException.invalid("模型地址必须是有效的 HTTP(S) 地址");
      }
      return uri;
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw ApiException.invalid("模型服务地址不合法");
    }
  }

  public URI endpoint(String base, String resource) {
    URI uri = validate(base);
    String path = uri.getPath().replaceAll("/+$", "").replaceAll("/(chat/completions|responses|models)$", "");
    if (path.isEmpty()) path = "/v1";
    return URI.create(uri.getScheme() + "://" + uri.getRawAuthority() + path + "/" + resource);
  }
}
