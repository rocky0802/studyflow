package com.studyflow.model.resolver;

import com.studyflow.common.ApiException;
import com.studyflow.model.enums.ModelProtocolEnum;
import java.net.URI;
import java.util.*;

public final class EndpointResolver {
  private EndpointResolver() {}
  public static String resource(String path) {
    if(path==null || path.length()>160 || !path.matches("/?[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*"))
      throw ApiException.invalid("端点只能是供应商下的相对路径");
    return path.replaceFirst("^/", "");
  }
  public static URI resolve(URI base, String path) {
    String prefix=base.getPath().replaceAll("/+$", "");
    for(var protocol: ModelProtocolEnum.values()) {
      if(protocol.path!=null && prefix.endsWith("/"+protocol.path)) {
        prefix=prefix.substring(0,prefix.length()-protocol.path.length()-1); break;
      }
    }
    prefix=prefix.replaceFirst("/models$", "").replaceAll("(?:/v1){2,}$","/v1");
    if(prefix.isEmpty()) prefix="/v1";
    String suffix=resource(path).replaceFirst("^(?:v1/){2,}","v1/");
    if(prefix.endsWith("/v1")) suffix=suffix.replaceFirst("^v1/", "");
    return URI.create(base.getScheme()+"://"+base.getRawAuthority()+prefix+"/"+suffix);
  }
}
