package com.studyflow.mail;

import com.studyflow.common.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public final class MailServerAddressPolicy {
  private final Set<String> trustedHosts;

  public MailServerAddressPolicy(@Value("${studyflow.mail.allowed-server-hosts:}") String allowedHosts) {
    trustedHosts = Arrays.stream(allowedHosts.split(","))
        .map(String::trim).filter(value -> !value.isEmpty())
        .map(value -> value.toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
  }

  public void validate(String host, int port) {
    if (host == null || host.isBlank() || port < 1 || port > 65535 || host.contains("/") || host.contains("@")) {
      throw ApiException.invalid("邮箱服务器地址或端口无效");
    }
    String normalized = host.trim().toLowerCase(Locale.ROOT);
    if (trustedHosts.contains(normalized)) return;
    try {
      InetAddress[] addresses = InetAddress.getAllByName(normalized);
      if (addresses.length == 0 || Arrays.stream(addresses).anyMatch(this::isNonPublic)) {
        throw ApiException.invalid("邮箱服务器解析到非公网地址。企业内部邮箱需由管理员加入 MAIL_ALLOWED_SERVER_HOSTS");
      }
    } catch (ApiException e) {
      throw e;
    } catch (Exception e) {
      throw ApiException.invalid("邮箱服务器域名无法解析");
    }
  }

  private boolean isNonPublic(InetAddress address) {
    if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
        || address.isSiteLocalAddress() || address.isMulticastAddress()) return true;
    byte[] bytes = address.getAddress();
    if (address instanceof Inet4Address) {
      int a = Byte.toUnsignedInt(bytes[0]);
      int b = Byte.toUnsignedInt(bytes[1]);
      return a == 0 || a == 10 || a == 127 || (a == 100 && b >= 64 && b <= 127)
          || (a == 169 && b == 254) || (a == 172 && b >= 16 && b <= 31)
          || (a == 192 && (b == 0 || b == 168)) || (a == 198 && (b == 18 || b == 19 || b == 51))
          || (a == 203 && b == 0 && Byte.toUnsignedInt(bytes[2]) == 113)
          || a >= 224;
    }
    if (address instanceof Inet6Address) {
      int first = Byte.toUnsignedInt(bytes[0]);
      return (first & 0xfe) == 0xfc || (first == 0x20 && Byte.toUnsignedInt(bytes[1]) == 0x01
          && Byte.toUnsignedInt(bytes[2]) == 0x0d && Byte.toUnsignedInt(bytes[3]) == 0xb8);
    }
    return true;
  }
}
