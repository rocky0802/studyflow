package com.studyflow.recording.service;

import com.studyflow.common.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 录音文件的落盘、读取与清理。目录结构与头像一致：{root}/{userId}/{audioKey}。 */
@Component
public class RecordingStorage {
  private static final Logger log = LoggerFactory.getLogger(RecordingStorage.class);
  private static final Map<String, String> MIME_EXTENSION = Map.of(
      "audio/webm", "webm",
      "audio/ogg", "ogg",
      "audio/mp4", "m4a",
      "audio/x-m4a", "m4a",
      "audio/mpeg", "mp3",
      "audio/wav", "wav",
      "audio/x-wav", "wav",
      "audio/flac", "flac");
  private static final Map<String, String> EXTENSION_MIME = Map.of(
      "webm", "audio/webm",
      "ogg", "audio/ogg",
      "m4a", "audio/mp4",
      "mp3", "audio/mpeg",
      "wav", "audio/wav",
      "flac", "audio/flac");
  private final Path root;
  private final long maxBytes;

  public RecordingStorage(@Value("${studyflow.recording.storage-directory:./data/recordings}") String directory,
                          @Value("${studyflow.recording.max-file-size-mb:100}") int maxFileSizeMb) {
    this.root = Path.of(directory).toAbsolutePath().normalize();
    this.maxBytes = Math.max(1, maxFileSizeMb) * 1024L * 1024L;
  }

  public long maxBytes() { return maxBytes; }

  public String store(long userId, String id, InputStream input, String contentType) {
    String mime = normalizeMime(contentType);
    String extension = MIME_EXTENSION.get(mime);
    if (extension == null) throw ApiException.invalid("请上传 webm、ogg、m4a、mp3、wav 或 flac 格式的音频");
    String key = id + "." + extension;
    Path target = path(userId, key);
    long written = 0;
    try {
      Files.createDirectories(target.getParent());
      try (OutputStream output = Files.newOutputStream(target, StandardOpenOption.CREATE,
          StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = input.read(buffer)) != -1) {
          written += read;
          if (written > maxBytes) {
            output.close();
            Files.deleteIfExists(target);
            throw new ApiException(413, "AUDIO_TOO_LARGE", "音频超过上限 " + (maxBytes / 1024 / 1024) + "MB");
          }
          output.write(buffer, 0, read);
        }
      }
    } catch (ApiException e) {
      throw e;
    } catch (IOException e) {
      removeQuietly(target);
      throw new ApiException(503, "RECORDING_STORAGE_UNAVAILABLE", "录音存储暂时不可用");
    }
    if (written == 0) {
      removeQuietly(target);
      throw ApiException.invalid("音频内容为空，请重新录制或上传");
    }
    return key;
  }

  public byte[] read(long userId, String audioKey) {
    Path file = path(userId, audioKey);
    if (!Files.isRegularFile(file)) throw ApiException.missing();
    try { return Files.readAllBytes(file); }
    catch (IOException e) { throw new ApiException(503, "RECORDING_STORAGE_UNAVAILABLE", "录音文件读取失败"); }
  }

  public Path path(long userId, String audioKey) {
    if (!validKey(audioKey)) throw ApiException.missing();
    return root.resolve(Long.toString(userId)).resolve(audioKey);
  }

  public String mimeOf(String audioKey) {
    if (audioKey == null || audioKey.lastIndexOf('.') < 0) return "application/octet-stream";
    return EXTENSION_MIME.getOrDefault(audioKey.substring(audioKey.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT),
        "application/octet-stream");
  }

  public void delete(long userId, String audioKey) {
    if (!validKey(audioKey)) return;
    removeQuietly(path(userId, audioKey));
  }

  private String normalizeMime(String contentType) {
    if (contentType == null) return "";
    String value = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
    if ("audio/webm".equals(value) || "audio/ogg".equals(value) || "audio/mp4".equals(value)) return value;
    return MIME_EXTENSION.containsKey(value) ? value : "";
  }

  private boolean validKey(String audioKey) { return audioKey != null && audioKey.matches("[A-Za-z0-9-]{8,40}\\.[a-z0-9]{2,5}"); }

  private void removeQuietly(Path file) {
    try { Files.deleteIfExists(file); }
    catch (IOException e) { log.warn("Unable to remove a recording file"); }
  }
}
