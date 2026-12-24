package com.studyflow.recording.service;

import com.studyflow.recording.dto.RecordingDtos.CreateRequest;
import com.studyflow.recording.dto.RecordingDtos.UpdateRequest;
import com.studyflow.recording.vo.RecordingView;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

/** 录音业务接口：转写与摘要是异步任务，接口只负责受理并返回最新状态。 */
public interface RecordingService {
  RecordingView.Capabilities capabilities(long user);
  RecordingView.Statistics statistics(long user);
  RecordingView create(long user, CreateRequest request);
  List<RecordingView> list(long user, String keyword, String scene, int limit);
  RecordingView detail(long user, String id);
  RecordingView update(long user, String id, UpdateRequest request);
  void delete(long user, String id);
  RecordingView upload(long user, String id, InputStream audio, String contentType);
  Path audioFile(long user, String id);
  String audioMime(long user, String id);
  RecordingView transcribe(long user, String id, String language);
  RecordingView summarize(long user, String id);
  ExportResult export(long user, String id, String format);

  record ExportResult(String filename, byte[] content, String contentType) {}
}
