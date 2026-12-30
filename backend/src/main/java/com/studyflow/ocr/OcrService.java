package com.studyflow.ocr;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.studyflow.common.ApiException;
import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class OcrService {
  private static final int MAX_BYTES = 5 * 1024 * 1024;
  private static final String NAME = "PP-OCRv6 Small";
  private static final String LANGUAGE = "zh-en";
  private final OcrClient client;
  private final AtomicBoolean busy = new AtomicBoolean();
  private final Map<String, Upload> uploads = new HashMap<>();
  private final Map<String, Completed> results = new HashMap<>();

  public OcrService(OcrClient client) { this.client = client; }

  public record Settings(String fileId, String mode, String engineId, String language, List<String> options, Double splitRatio) {}
  record Upload(long owner, String name, byte[] bytes, Instant expires) {}
  record Task(String id, String fileId, String fileName, int fileSize, String mode, String engineId,
              String engineName, String language, String status, int progress, long durationMs,
              Instant createdAt, Instant completedAt) {}
  record Completed(long owner, Task task, ObjectNode result, Instant expires) {}

  Map<String, Object> engine() {
    return Map.of("id", OcrClient.ENGINE, "name", NAME, "type", "OCR", "available", client.available(),
        "supportedModes", List.of("GENERAL", "HANDWRITING"), "supportedLanguages", List.of(LANGUAGE), "options", List.of(),
        "unavailableReason", "请先启动本机 OCR 服务，再点击重新检测。");
  }

  Map<String, Object> capabilities() {
    return Map.of("engines", List.of(engine()), "languages", List.of(Map.of("id", LANGUAGE, "name", "中英文混合")),
        "maxFileSize", MAX_BYTES, "maxPixels", 16_000_000, "maxBatchSize", 20, "maxConcurrency", 1,
        "cancellation", false, "history", false, "resultEditing", false);
  }

  @Scheduled(fixedDelay = 60000)
  synchronized void cleanup() {
    Instant now = Instant.now();
    uploads.values().removeIf(file -> !file.expires().isAfter(now));
    results.values().removeIf(item -> !item.expires().isAfter(now));
  }

  synchronized String upload(long owner, MultipartFile file) throws IOException {
    cleanup();
    if (file.isEmpty() || file.getSize() > MAX_BYTES) throw ApiException.invalid("请选择 5 MB 以内的非空图片。");
    if (uploads.size() >= 12 || uploads.values().stream().filter(f -> f.owner() == owner).count() >= 3) {
      throw new ApiException(429, "OCR_UPLOAD_LIMIT", "待识别图片过多，请稍后重试。");
    }
    String name = file.getOriginalFilename();
    if (name == null || name.isBlank() || name.length() > 255) name = "image";
    String id = UUID.randomUUID().toString();
    uploads.put(id, new Upload(owner, name, file.getBytes(), Instant.now().plusSeconds(120)));
    return id;
  }

  private synchronized Upload take(long owner, String id) {
    Upload file = uploads.get(id);
    if (file == null || file.owner() != owner || !file.expires().isAfter(Instant.now())) {
      throw ApiException.missing();
    }
    return uploads.remove(id);
  }

  Task create(long owner, Settings settings) {
    if (!OcrClient.ENGINE.equals(settings.engineId()) || !("GENERAL".equals(settings.mode()) || "HANDWRITING".equals(settings.mode()))
        || !LANGUAGE.equals(settings.language()) || (settings.options() != null && !settings.options().isEmpty())) {
      throw ApiException.invalid("当前引擎支持通用文字和手写笔记，请选择中英文混合识别。");
    }
    Double split = settings.splitRatio();
    if (split != null && (!Double.isFinite(split) || split < 0.05 || split > 0.95)) {
      throw ApiException.invalid("分隔线位置应在图片宽度的 5% 至 95% 之间。");
    }
    Upload file = take(owner, settings.fileId());
    if (!busy.compareAndSet(false, true)) {
      throw new ApiException(429, "OCR_BUSY", "识别引擎正忙，请稍后重新识别。");
    }
    try {
      Instant start = Instant.now();
      long nanos = System.nanoTime();
      ObjectNode result = client.recognize(file.bytes(), split, "HANDWRITING".equals(settings.mode()));
      String id = UUID.randomUUID().toString();
      Instant end = Instant.now();
      Task task = new Task(id, settings.fileId(), file.name(), file.bytes().length, settings.mode(),
          OcrClient.ENGINE, NAME, LANGUAGE, "COMPLETED", 100, (System.nanoTime() - nanos) / 1_000_000, start, end);
      remember(id, new Completed(owner, task, result.put("taskId", id), end.plusSeconds(600)));
      return task;
    } finally {
      busy.set(false);
    }
  }

  private synchronized void remember(String id, Completed item) {
    cleanup();
    if (results.size() >= 100) {
      throw new ApiException(429, "OCR_RESULT_LIMIT", "临时结果已满，请稍后重试。");
    }
    results.put(id, item);
  }

  private synchronized Completed find(long owner, String id) {
    Completed item = results.get(id);
    if (item == null || item.owner() != owner || !item.expires().isAfter(Instant.now())) {
      throw ApiException.missing();
    }
    return item;
  }

  Task task(long owner, String id) { return find(owner, id).task(); }
  ObjectNode result(long owner, String id) { return find(owner, id).result(); }
}
