package com.studyflow.recording.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * OpenAI 兼容的语音转写客户端：POST {base-url}/audio/transcriptions（multipart）。
 * 默认指向局域网内的 faster-whisper 服务，也可通过环境变量切到任何兼容服务商。
 */
@Component
public class AsrClient {
  private static final Logger log = LoggerFactory.getLogger(AsrClient.class);
  private final String endpoint;
  private final String model;
  private final String apiKey;
  private final Duration timeout;
  private final ObjectMapper json;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

  public AsrClient(@Value("${studyflow.recording.asr.base-url:}") String baseUrl,
                   @Value("${studyflow.recording.asr.model:large-v3}") String model,
                   @Value("${studyflow.recording.asr.api-key:}") String apiKey,
                   @Value("${studyflow.recording.asr.timeout-seconds:900}") int timeoutSeconds,
                   ObjectMapper json) {
    String normalized = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
    this.endpoint = normalized.isEmpty() ? "" : normalized + "/audio/transcriptions";
    this.model = model == null || model.isBlank() ? "large-v3" : model.trim();
    this.apiKey = apiKey == null ? "" : apiKey.trim();
    this.timeout = Duration.ofSeconds(Math.max(30, timeoutSeconds));
    this.json = json;
  }

  public boolean available() { return !endpoint.isEmpty(); }

  /** 返回转写文本；未配置转写服务时抛 503，调用方据此把状态置为 unavailable。 */
  public String transcribe(byte[] audio, String filename, String mimeType, String language) {
    if (!available()) throw new ApiException(503, "ASR_UNAVAILABLE", "转写服务尚未配置");
    String boundary = "----StudyFlowAsr" + UUID.randomUUID().toString().replace("-", "");
    ByteArrayOutputStream body = new ByteArrayOutputStream(audio.length + 2048);
    field(body, boundary, "model", model);
    field(body, boundary, "response_format", "json");
    field(body, boundary, "temperature", "0");
    if (language != null && !language.isBlank()) field(body, boundary, "language", language);
    write(body, "--" + boundary + "\r\n");
    write(body, "Content-Disposition: form-data; name=\"file\"; filename=\"" + safeName(filename) + "\"\r\n");
    write(body, "Content-Type: " + (mimeType == null || mimeType.isBlank() ? "application/octet-stream" : mimeType) + "\r\n\r\n");
    write(body, audio);
    write(body, "\r\n--" + boundary + "--\r\n");

    HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(endpoint)).timeout(timeout)
        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
        .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
    if (!apiKey.isEmpty()) request.header("Authorization", "Bearer " + apiKey);
    try {
      HttpResponse<byte[]> response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        log.warn("ASR upstream returned {} for {} bytes", response.statusCode(), audio.length);
        throw new ApiException(502, "ASR_FAILED", "转写服务返回异常，请稍后重试");
      }
      String text = json.readTree(response.body()).path("text").asText("");
      return text.trim();
    } catch (ApiException e) {
      throw e;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ApiException(503, "ASR_INTERRUPTED", "转写任务被中断");
    } catch (Exception e) {
      log.warn("ASR request failed: {}", e.getClass().getSimpleName());
      throw new ApiException(502, "ASR_FAILED", "无法连接转写服务，请确认服务已启动");
    }
  }

  /** 把界面上的中文语种名映射成 whisper 语言码，无法识别时交给服务自动判断。 */
  public static String languageCode(String label) {
    if (label == null || label.isBlank()) return null;
    String value = label.trim().toLowerCase(Locale.ROOT);
    return switch (value) {
      case "中文", "汉语", "普通话", "zh", "zh-cn", "chinese" -> "zh";
      case "英文", "英语", "en", "english" -> "en";
      case "粤语", "yue", "cantonese" -> "yue";
      case "日语", "ja", "japanese" -> "ja";
      case "韩语", "ko", "korean" -> "ko";
      case "自动", "auto" -> null;
      default -> value.length() <= 8 && value.matches("[a-z-]+") ? value : null;
    };
  }

  private void field(ByteArrayOutputStream body, String boundary, String name, String value) {
    write(body, "--" + boundary + "\r\n");
    write(body, "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n");
    write(body, value + "\r\n");
  }

  private String safeName(String filename) {
    if (filename == null || filename.isBlank()) return "audio";
    return filename.replaceAll("[^A-Za-z0-9._-]", "_");
  }

  private void write(ByteArrayOutputStream body, String text) { write(body, text.getBytes(StandardCharsets.UTF_8)); }

  private void write(ByteArrayOutputStream body, byte[] bytes) { body.write(bytes, 0, bytes.length); }
}
