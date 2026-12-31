package com.studyflow.recording.service;

import com.studyflow.recording.dto.RecordingDtos.*;
import com.studyflow.recording.vo.RecordingView;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

public interface RecordingService {
  record Audio(Path path,String mime,String extension) {}
  RecordingView.Capabilities capabilities(long user);
  RecordingView.Statistics statistics(long user);
  RecordingView create(long user,Create body);
  RecordingView upload(long user,String id,InputStream input);
  Audio audio(long user,String id);
  List<RecordingView> list(long user,String keyword,String scene,int limit,int offset);
  RecordingView detail(long user,String id);
  RecordingView edit(long user,String id,Edit changes);
  void delete(long user,String id);
  RecordingView start(long user,String id,String type,Task request);
  String note(long user,String id);
  String knowledge(long user,String id,String baseId);
  String export(long user,String id,String format);
}
