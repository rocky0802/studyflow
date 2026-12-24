package com.studyflow.bot;

import com.studyflow.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Locale;

/** Validates user-supplied OneBot endpoints before the server makes a request. */
@Component
public class BotEndpointPolicy {
  private final List<String> allowlist;

  public BotEndpointPolicy(@Value("${studyflow.bot.allowed-endpoints:}") String configured) {
    allowlist = configured == null ? List.of() : List.of(configured.split(",")).stream()
        .map(String::trim).filter(value -> !value.isBlank()).map(String::toLowerCase).toList();
  }

  public URI validate(String value) {
    try {
      URI uri = URI.create(value);
      String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
      String host = uri.getHost();
      if (!(scheme.equals("http") || scheme.equals("https")) || host == null || uri.getUserInfo() != null
          || uri.getFragment() != null) {
        throw ApiException.invalid("OneBot 地址必须是有效的 HTTP(S) 地址");
      }
      String normalizedHost = host.toLowerCase(Locale.ROOT);
      String hostPort = normalizedHost + (uri.getPort() < 0 ? "" : ":" + uri.getPort());
      if (allowlist.stream().anyMatch(entry -> entry.equals(normalizedHost) || entry.equals(hostPort))) return uri;
      if (normalizedHost.equals("localhost") || normalizedHost.equals("metadata.google.internal")
          || normalizedHost.equals("instance-data.ec2.internal")) {
        throw blocked();
      }
      for (InetAddress address : InetAddress.getAllByName(host)) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
            || address.isSiteLocalAddress() || address.isMulticastAddress()
            || address.getHostAddress().equals("169.254.169.254")) throw blocked();
      }
      return uri;
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw ApiException.invalid("OneBot 地址不合法或无法解析");
    }
  }

  private static ApiException blocked() {
    return new ApiException(400, "BOT_ENDPOINT_BLOCKED", "出于安全原因，OneBot 地址指向了受限制的网络");
  }
}
