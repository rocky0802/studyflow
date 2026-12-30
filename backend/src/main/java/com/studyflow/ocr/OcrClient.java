package com.studyflow.ocr;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyflow.common.ApiException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
class OcrClient {
  static final String ENGINE = "pp-ocrv6-small";
  private final RestClient client;

  OcrClient(@Value("${OCR_PORT:8765}") int port) {
    var factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(Duration.ofSeconds(2));
    factory.setReadTimeout(Duration.ofSeconds(90));
    client = RestClient.builder().baseUrl("http://127.0.0.1:" + port).requestFactory(factory).build();
  }

  boolean available() {
    try {
      var health = client.get().uri("/health").retrieve().body(ObjectNode.class);
      return health != null && ENGINE.equals(health.path("engine").asText());
    } catch (RestClientException e) {
      return false;
    }
  }

  ObjectNode recognize(byte[] image, Double splitRatio, boolean handwriting) {
    try {
      var result = client.post().uri(uri -> uri.path("/recognize")
          .queryParam("handwriting", handwriting)
          .queryParamIfPresent("split_ratio", java.util.Optional.ofNullable(splitRatio)).build()).contentType(MediaType.APPLICATION_OCTET_STREAM)
          .body(image).retrieve().body(ObjectNode.class);
      if (result == null || !result.path("originalText").isTextual() || !result.path("blocks").isArray()) {
        throw new ApiException(502, "OCR_BAD_RESPONSE", "识别服务返回的数据不完整。");
      }
      return result;
    } catch (RestClientResponseException e) {
      throw switch (e.getStatusCode().value()) {
        case 400, 415 -> ApiException.invalid("无法读取图片，请使用有效的 PNG、JPEG 或 WebP。");
        case 413 -> ApiException.invalid("图片过大，请缩小图片后重试。");
        case 429 -> new ApiException(429, "OCR_BUSY", "引擎正在处理其他图片，请稍后重试。");
        default -> new ApiException(502, "OCR_FAILED", "识别失败，请重试或检查本机 OCR 服务。");
      };
    } catch (RestClientException e) {
      throw new ApiException(503, "OCR_OFFLINE", "本机 OCR 服务连接失败或超时，请检查服务后重试。");
    }
  }
}
