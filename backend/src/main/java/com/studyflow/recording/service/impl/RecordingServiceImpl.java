package com.studyflow.recording.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyflow.common.ApiException;
import com.studyflow.recording.dto.RecordingDtos.Bookmark;
import com.studyflow.recording.dto.RecordingDtos.CreateRequest;
import com.studyflow.recording.dto.RecordingDtos.UpdateRequest;
import com.studyflow.recording.entity.Recording;
import com.studyflow.recording.mapper.RecordingMapper;
import com.studyflow.recording.service.AsrClient;
import com.studyflow.recording.service.RecordingService;
import com.studyflow.recording.service.RecordingStorage;
import com.studyflow.recording.service.RecordingWorker;
import com.studyflow.recording.vo.RecordingView;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecordingServiceImpl implements RecordingService {
  private static final List<String> SCENES = List.of("课堂学习", "学术讲座", "科研讨论", "小组学习", "个人学习", "其他场景");
  private final RecordingMapper recordings;
  private final RecordingStorage storage;
  private final RecordingWorker worker;
  private final AsrClient asr;
  private final ObjectMapper json;
  private final Executor executor;

  public RecordingServiceImpl(RecordingMapper recordings, RecordingStorage storage, RecordingWorker worker,
      AsrClient asr, ObjectMapper json, @Qualifier("aiExecutor") Executor executor) {
    this.recordings = recordings; this.storage = storage; this.worker = worker;
    this.asr = asr; this.json = json; this.executor = executor;
  }

  @Override
  public RecordingView.Capabilities capabilities(long user) {
    return new RecordingView.Capabilities(asr.available(), true, storage.maxBytes());
  }

  @Override
  public RecordingView.Statistics statistics(long user) {
    Map<String, Object> row = recordings.statistics(user);
    return new RecordingView.Statistics(number(row, "total"), number(row, "duration_ms"),
        number(row, "transcribed"), number(row, "summarized"));
  }

  @Override
  @Transactional
  public RecordingView create(long user, CreateRequest request) {
    Recording recording = new Recording();
    // 前端录音时先生成本地 UUID 用于分片存储，这里沿用同一个 id，避免两套标识。
    String id = request.id() == null || request.id().isBlank() ? UUID.randomUUID().toString() : request.id();
    if (recordings.selectById(id) != null) id = UUID.randomUUID().toString();
    recording.setId(id);
    recording.setUserId(user);
    recording.setTitle(text(request.title(), 200, "未命名录音"));
    recording.setCourse(text(request.course(), 120, ""));
    recording.setScene(scene(request.scene()));
    recording.setLanguage(text(request.language(), 32, "中文"));
    recording.setDurationMs(Math.max(0, request.durationMs() == null ? 0 : request.durationMs()));
    recording.setSizeBytes(Math.max(0, request.sizeBytes() == null ? 0 : request.sizeBytes()));
    recording.setMimeType(text(request.mimeType(), 80, "audio/webm"));
    recording.setBookmarksJson(writeBookmarks(request.bookmarks()));
    recording.setTranscriptionStatus("unavailable");
    recording.setSummaryStatus("unavailable");
    recording.setCreatedAt(LocalDateTime.now());
    recording.setUpdatedAt(LocalDateTime.now());
    recordings.insert(recording);
    return view(recording);
  }

  @Override
  public List<RecordingView> list(long user, String keyword, String scene, int limit) {
    var query = Wrappers.<Recording>lambdaQuery().eq(Recording::getUserId, user);
    if (keyword != null && !keyword.isBlank()) {
      String value = keyword.trim();
      query.and(c -> c.like(Recording::getTitle, value).or().like(Recording::getCourse, value));
    }
    if (scene != null && !scene.isBlank()) query.eq(Recording::getScene, scene.trim());
    query.orderByDesc(Recording::getCreatedAt).last("LIMIT " + Math.min(Math.max(limit, 1), 200));
    return recordings.selectList(query).stream().map(this::view).toList();
  }

  @Override
  public RecordingView detail(long user, String id) { return view(require(user, id)); }

  @Override
  @Transactional
  public RecordingView update(long user, String id, UpdateRequest request) {
    Recording recording = require(user, id);
    var update = Wrappers.<Recording>lambdaUpdate().eq(Recording::getId, recording.getId());
    if (request.title() != null) update.set(Recording::getTitle, text(request.title(), 200, "未命名录音"));
    if (request.course() != null) update.set(Recording::getCourse, text(request.course(), 120, ""));
    if (request.scene() != null) update.set(Recording::getScene, scene(request.scene()));
    if (request.language() != null) update.set(Recording::getLanguage, text(request.language(), 32, "中文"));
    if (request.durationMs() != null) update.set(Recording::getDurationMs, Math.max(0, request.durationMs()));
    if (request.bookmarks() != null) update.set(Recording::getBookmarksJson, writeBookmarks(request.bookmarks()));
    recordings.update(null, update);
    return view(require(user, id));
  }

  @Override
  @Transactional
  public void delete(long user, String id) {
    Recording recording = require(user, id);
    storage.delete(user, recording.getAudioKey());
    recordings.deleteById(recording.getId());
  }

  @Override
  @Transactional
  public RecordingView upload(long user, String id, InputStream audio, String contentType) {
    Recording recording = require(user, id);
    String key = storage.store(user, recording.getId(), audio, contentType);
    long size = 0;
    try { size = java.nio.file.Files.size(storage.path(user, key)); }
    catch (java.io.IOException ignored) { /* 大小仅用于展示，读取失败不影响入库 */ }
    String previous = recording.getAudioKey();
    recordings.update(null, Wrappers.<Recording>lambdaUpdate().eq(Recording::getId, recording.getId())
        .set(Recording::getAudioKey, key)
        .set(Recording::getMimeType, storage.mimeOf(key))
        .set(Recording::getSizeBytes, size)
        .set(Recording::getTranscriptionStatus, "unavailable")
        .set(Recording::getSummaryStatus, "unavailable")
        .set(Recording::getTranscriptText, null)
        .set(Recording::getSummaryText, null)
        .set(Recording::getLastError, null));
    if (previous != null && !previous.equals(key)) storage.delete(user, previous);
    return view(require(user, id));
  }

  @Override
  public Path audioFile(long user, String id) {
    Recording recording = require(user, id);
    if (recording.getAudioKey() == null) throw ApiException.missing();
    return storage.path(user, recording.getAudioKey());
  }

  @Override
  public String audioMime(long user, String id) {
    Recording recording = require(user, id);
    return storage.mimeOf(recording.getAudioKey());
  }

  @Override
  @Transactional
  public RecordingView transcribe(long user, String id, String language) {
    Recording recording = require(user, id);
    if (recording.getAudioKey() == null) throw ApiException.invalid("请先上传录音文件再转写");
    if (!asr.available()) {
      recordings.update(null, Wrappers.<Recording>lambdaUpdate().eq(Recording::getId, recording.getId())
          .set(Recording::getLastError, "转写服务尚未配置，请联系管理员"));
      return view(require(user, id));
    }
    if ("waiting".equals(recording.getTranscriptionStatus()) || "processing".equals(recording.getTranscriptionStatus())) {
      return view(recording);
    }
    var update = Wrappers.<Recording>lambdaUpdate().eq(Recording::getId, recording.getId())
        .set(Recording::getTranscriptionStatus, "waiting")
        .set(Recording::getLastError, null);
    if (language != null && !language.isBlank()) update.set(Recording::getLanguage, text(language, 32, "中文"));
    recordings.update(null, update);
    executor.execute(() -> worker.transcribe(user, recording.getId()));
    return view(require(user, id));
  }

  @Override
  @Transactional
  public RecordingView summarize(long user, String id) {
    Recording recording = require(user, id);
    if (recording.getTranscriptText() == null || recording.getTranscriptText().isBlank()) {
      throw new ApiException(409, "TRANSCRIPT_REQUIRED", "请先完成转写后再生成摘要");
    }
    if ("waiting".equals(recording.getSummaryStatus())) return view(recording);
    recordings.update(null, Wrappers.<Recording>lambdaUpdate().eq(Recording::getId, recording.getId())
        .set(Recording::getSummaryStatus, "waiting")
        .set(Recording::getLastError, null));
    executor.execute(() -> worker.summarize(user, recording.getId()));
    return view(require(user, id));
  }

  @Override
  public ExportResult export(long user, String id, String format) {
    Recording recording = require(user, id);
    String safeTitle = recording.getTitle().replaceAll("[\\\\/:*?\"<>|]", "_");
    String normalized = format == null ? "markdown" : format.trim().toLowerCase();
    if ("json".equals(normalized)) {
      try {
        String body = json.writeValueAsString(view(recording));
        return new ExportResult(safeTitle + ".json", body.getBytes(StandardCharsets.UTF_8), "application/json");
      } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
        throw new ApiException(503, "EXPORT_FAILED", "导出失败，请稍后重试");
      }
    }
    boolean plain = "txt".equals(normalized) || "text".equals(normalized);
    String content = markdown(recording);
    if (plain) content = content.replaceAll("^#+\\s*", "").replace("**", "");
    return new ExportResult(safeTitle + (plain ? ".txt" : ".md"), content.getBytes(StandardCharsets.UTF_8),
        plain ? "text/plain;charset=UTF-8" : "text/markdown;charset=UTF-8");
  }

  private String markdown(Recording recording) {
    StringBuilder builder = new StringBuilder();
    builder.append("# ").append(recording.getTitle()).append("\n\n");
    builder.append("- 课程：").append(recording.getCourse().isBlank() ? "未设置" : recording.getCourse()).append('\n');
    builder.append("- 场景：").append(recording.getScene()).append('\n');
    builder.append("- 时长：").append(duration(recording.getDurationMs())).append('\n');
    builder.append("- 创建时间：").append(created(recording)).append("\n\n");
    builder.append("## 摘要\n\n").append(recording.getSummaryText() == null || recording.getSummaryText().isBlank()
        ? "尚未生成摘要。" : recording.getSummaryText()).append("\n\n");
    builder.append("## 转写全文\n\n").append(recording.getTranscriptText() == null || recording.getTranscriptText().isBlank()
        ? "尚未完成转写。" : recording.getTranscriptText()).append('\n');
    List<Bookmark> bookmarks = readBookmarks(recording.getBookmarksJson());
    if (!bookmarks.isEmpty()) {
      builder.append("\n## 课堂重点\n\n");
      for (Bookmark bookmark : bookmarks) {
        builder.append("- ").append(duration(bookmark.timestampMs() == null ? 0 : bookmark.timestampMs()))
            .append(' ').append(bookmark.title() == null ? "重点" : bookmark.title()).append('\n');
      }
    }
    return builder.toString();
  }

  private Recording require(long user, String id) {
    Recording recording = recordings.selectOne(Wrappers.<Recording>lambdaQuery()
        .eq(Recording::getId, id).eq(Recording::getUserId, user));
    if (recording == null) throw ApiException.missing();
    return recording;
  }

  private RecordingView view(Recording recording) {
    return new RecordingView(recording.getId(), recording.getTitle(), recording.getCourse(), recording.getScene(),
        recording.getLanguage(), value(recording.getDurationMs()), value(recording.getSizeBytes()),
        created(recording), recording.getMimeType(),
        recording.getAudioKey() == null ? null : "/api/recordings/" + recording.getId() + "/audio",
        readBookmarks(recording.getBookmarksJson()),
        recording.getTranscriptionStatus(), recording.getSummaryStatus(),
        recording.getTranscriptText(), recording.getSummaryText(), recording.getLastError());
  }

  private String created(Recording recording) {
    LocalDateTime created = recording.getCreatedAt() == null ? LocalDateTime.now() : recording.getCreatedAt();
    // 数据库按 JVM 本地时间写入 TIMESTAMP，转成 ISO 时必须按同一时区解释，否则会整体偏移。
    return created.atZone(java.time.ZoneId.systemDefault()).toInstant().toString();
  }

  private String duration(long millis) {
    long totalSeconds = millis / 1000;
    return DateTimeFormatter.ofPattern("HH:mm:ss").format(java.time.LocalTime.ofSecondOfDay(Math.min(totalSeconds, 86399)));
  }

  private List<Bookmark> readBookmarks(String value) {
    if (value == null || value.isBlank()) return List.of();
    try { return json.readValue(value, new TypeReference<List<Bookmark>>() {}); }
    catch (Exception e) { return List.of(); }
  }

  private String writeBookmarks(List<Bookmark> bookmarks) {
    if (bookmarks == null || bookmarks.isEmpty()) return null;
    try { return json.writeValueAsString(bookmarks); }
    catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw ApiException.invalid("重点标记格式不正确"); }
  }

  private String scene(String value) {
    if (value == null || value.isBlank()) return "其他场景";
    String trimmed = value.trim();
    return SCENES.contains(trimmed) ? trimmed : "其他场景";
  }

  private String text(String value, int max, String fallback) {
    if (value == null || value.isBlank()) return fallback;
    String trimmed = value.trim();
    return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
  }

  private long value(Long number) { return number == null ? 0 : number; }

  private long number(Map<String, Object> row, String key) {
    Object value = row == null ? null : row.get(key);
    return value instanceof Number number ? number.longValue() : 0;
  }
}
