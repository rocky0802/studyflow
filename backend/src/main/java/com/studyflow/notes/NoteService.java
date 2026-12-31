package com.studyflow.notes;

import java.util.List;
import java.util.Map;

public interface NoteService {
  record Digest(String title,String summary) {}
  List<Digest> weeklyDigests(long user,java.time.Instant from,java.time.Instant until);
  Map<String, Object> list(long userId, String filter, String id, String keyword,
      String sort, int page, int pageSize, String source);
  Map<String, Object> get(long userId, String id);
  Map<String, Object> create(long userId, Map<String, Object> request);
  Map<String, Object> update(long userId, String id, Map<String, Object> request,
      Integer expectedVersion);
  Map<String, Object> duplicate(long userId, String id);
  void trash(long userId, String id);
  Map<String, Object> restore(long userId, String id);
  void permanentlyDelete(long userId, String id);
  void clearTrash(long userId);
  Map<String, Object> restoreVersion(long userId, String id, String versionId);
  List<Map<String, Object>> folders(long userId);
  Map<String, Object> saveFolder(long userId, String id, Map<String, Object> request);
  void deleteFolder(long userId, String id);
  List<Map<String, Object>> tags(long userId);
  Map<String, Object> saveTag(long userId, String id, Map<String, Object> request);
  void deleteTag(long userId, String id);
  List<Map<String, Object>> versions(long userId, String id);
  Map<String, Object> statistics(long userId);
  Map<String, Object> export(long userId, String id, String format);
}
