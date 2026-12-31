package com.studyflow.notes;

import com.studyflow.common.ApiException;
import com.studyflow.notification.event.Notice;
import com.studyflow.notification.event.NoticeKind;
import org.springframework.context.ApplicationEventPublisher;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotesService implements NoteService {
  private static final int MAX_CONTENT_LENGTH = 1_000_000;
  private static final int MAX_TAGS_PER_NOTE = 20;
  private static final int MAX_FOLDER_DEPTH = 8;
  private static final int MAX_VERSION_COUNT = 100;

  private final JdbcTemplate jdbc;

  private final ApplicationEventPublisher events;
  public NotesService(JdbcTemplate jdbc,ApplicationEventPublisher events) {
    this.events = events;
    this.jdbc = jdbc;
  }

  public List<Digest> weeklyDigests(long user,java.time.Instant from,java.time.Instant until) {
    return jdbc.query("""
        SELECT title,summary FROM studyflow_notes WHERE user_id=? AND deleted_at IS NULL
        AND source_type<>'SCHEDULED_TASK' AND updated_at>=? AND updated_at<?
        ORDER BY updated_at DESC,id DESC LIMIT 10
        """,(rs,n)->new Digest(rs.getString("title"),rs.getString("summary")),
        user,java.sql.Timestamp.from(from),java.sql.Timestamp.from(until));
  }

  public Map<String, Object> list(long userId, String filter, String id, String keyword,
      String sort, int page, int pageSize, String source) {
    if (page < 1 || pageSize < 1 || pageSize > 100) {
      throw ApiException.invalid("分页参数无效");
    }

    boolean trash = "trash".equals(filter);
    StringBuilder where = new StringBuilder(" WHERE n.user_id=? AND ");
    List<Object> args = new ArrayList<>(List.of(userId));
    where.append(trash ? "n.deleted_at IS NOT NULL" : "n.deleted_at IS NULL");

    if (source != null && !source.isBlank()) {
      where.append(" AND n.source_type=?");
      args.add(source);
    }
    if (keyword != null && !keyword.isBlank()) {
      where.append(" AND (n.title LIKE ? OR n.content LIKE ? OR EXISTS (");
      where.append("SELECT 1 FROM studyflow_note_tag_relations r ");
      where.append("JOIN studyflow_note_tags t ON t.id=r.tag_id ");
      where.append("WHERE r.note_id=n.id AND t.user_id=n.user_id AND t.name LIKE ?))");
      String pattern = "%" + keyword.strip() + "%";
      args.add(pattern);
      args.add(pattern);
      args.add(pattern);
    }
    appendFilter(where, args, filter, id);

    long total = jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_notes n" + where,
        Long.class, args.toArray());
    args.add((page - 1) * pageSize);
    args.add(pageSize);

    String select = "SELECT n.*,(SELECT GROUP_CONCAT(CAST(r.tag_id AS CHAR) SEPARATOR ',') "
        + "FROM studyflow_note_tag_relations r WHERE r.note_id=n.id) AS tag_ids "
        + "FROM studyflow_notes n";
    String orderBy = orderBy(sort, trash);
    List<Map<String, Object>> items = jdbc.query(select + where + " ORDER BY " + orderBy
        + " LIMIT ?,?", this::summary, args.toArray());
    return Map.of("items", items, "total", total);
  }

  public Map<String, Object> get(long userId, String id) {
    Map<String, Object> note = findNote(userId, id);
    note.put("tags", tagIds(userId, id));
    return note;
  }

  @Transactional
  public Map<String, Object> create(long userId, Map<String, Object> request) {
    String title = text(request, "title", "未命名笔记");
    String content = text(request, "content", "");
    String sourceType = text(request, "sourceType", "MANUAL");
    String sourceId = text(request, "sourceId", null);
    validateNote(title, content);
    validateSource(userId, sourceType, sourceId);
    if (sourceId != null && sourceId.length() > 64) {
      throw ApiException.invalid("笔记来源 ID 不能超过 64 个字符");
    }

    Long folderId = nullableId(request.get("folderId"));
    if (folderId != null) {
      requireFolder(userId, folderId);
    }
    List<?> tags = listValue(request.get("tags"));
    validateTags(userId, tags);

    long noteId = insert("""
        INSERT INTO studyflow_notes(user_id,folder_id,title,content,content_format,summary,
          source_type,source_id,word_count)
        VALUES(?,?,?,?,?,?,?,?,?)
        """, userId, folderId, title, content, "MARKDOWN", summarize(content), sourceType,
        sourceId, wordCount(content));
    replaceTags(userId, noteId, tags);
    saveVersion(userId, noteId, 1, title, content, "CREATE");
    events.publishEvent(Notice.qq(userId,NoticeKind.NOTE_CREATED,String.valueOf(noteId),String.valueOf(noteId)));
    return get(userId, String.valueOf(noteId));
  }

  @Transactional
  public Map<String, Object> update(long userId, String id, Map<String, Object> request,
      Integer expectedVersion) {
    Map<String, Object> current = findNote(userId, id);
    if (current.get("deletedAt") != null) {
      throw new ApiException(409, "NOTE_IN_TRASH", "回收站笔记不能编辑");
    }
    if (expectedVersion == null
        || ((Number) current.get("version")).intValue() != expectedVersion) {
      throw versionConflict();
    }

    String title = request.containsKey("title")
        ? text(request, "title", "") : String.valueOf(current.get("title"));
    String content = request.containsKey("content")
        ? text(request, "content", "") : String.valueOf(current.get("content"));
    validateNote(title, content);

    Long folderId = request.containsKey("folderId")
        ? nullableId(request.get("folderId")) : nullableId(current.get("folderId"));
    if (folderId != null) {
      requireFolder(userId, folderId);
    }
    List<?> tags = listValue(request.get("tags"));
    if (request.containsKey("tags")) {
      validateTags(userId, tags);
    }

    int changed = jdbc.update("""
        UPDATE studyflow_notes
        SET title=?,content=?,folder_id=?,summary=?,word_count=?,
          is_favorite=COALESCE(?,is_favorite),is_pinned=COALESCE(?,is_pinned),
          version=version+1,updated_at=CURRENT_TIMESTAMP(3)
        WHERE id=? AND user_id=? AND version=?
        """, title, content, folderId, summarize(content), wordCount(content),
        request.get("favorite"), request.get("pinned"), id, userId, expectedVersion);
    if (changed != 1) {
      throw versionConflict();
    }

    long noteId = Long.parseLong(id);
    if (request.containsKey("tags")) {
      replaceTags(userId, noteId, tags);
    }
    saveVersionIfDue(userId, noteId, expectedVersion + 1, title, content);
    return get(userId, id);
  }

  @Transactional
  public Map<String, Object> duplicate(long userId, String id) {
    Map<String, Object> original = findNote(userId, id);
    Map<String, Object> copy = new LinkedHashMap<>();
    String originalTitle = text(original, "title", "未命名笔记");
    copy.put("title", originalTitle.substring(0, Math.min(190, originalTitle.length())) + "（副本）");
    copy.put("content", original.get("content"));
    copy.put("folderId", original.get("folderId"));
    copy.put("tags", tagIds(userId, id));
    copy.put("sourceType", original.get("sourceType"));
    copy.put("sourceId", original.get("sourceId"));
    return create(userId, copy);
  }

  @Transactional
  public void trash(long userId, String id) {
    findNote(userId, id);
    jdbc.update("UPDATE studyflow_notes SET deleted_at=CURRENT_TIMESTAMP(3),version=version+1 "
        + "WHERE id=? AND user_id=?", id, userId);
  }

  @Transactional
  public Map<String, Object> restore(long userId, String id) {
    findNote(userId, id);
    jdbc.update("UPDATE studyflow_notes SET deleted_at=NULL,version=version+1 "
        + "WHERE id=? AND user_id=?", id, userId);
    return get(userId, id);
  }

  @Transactional
  public void permanentlyDelete(long userId, String id) {
    Map<String, Object> note = findNote(userId, id);
    if (note.get("deletedAt") == null) {
      throw new ApiException(409, "NOTE_NOT_IN_TRASH", "请先将笔记移入回收站");
    }
    jdbc.update("DELETE FROM studyflow_notes WHERE id=? AND user_id=?", id, userId);
  }

  @Transactional
  public void clearTrash(long userId) {
    jdbc.update("DELETE FROM studyflow_notes WHERE user_id=? AND deleted_at IS NOT NULL", userId);
  }

  @Transactional
  public Map<String, Object> restoreVersion(long userId, String id, String versionId) {
    Map<String, Object> current = findNote(userId, id);
    Map<String, Object> snapshot = jdbc.query("""
        SELECT title_snapshot,content_snapshot FROM studyflow_note_versions
        WHERE id=? AND note_id=? AND user_id=?
        """, (result, row) -> Map.<String, Object>of(
            "title", result.getString("title_snapshot"),
            "content", result.getString("content_snapshot")), versionId, id, userId)
        .stream().findFirst().orElseThrow(ApiException::missing);
    int version = ((Number) current.get("version")).intValue();
    String title = String.valueOf(snapshot.get("title"));
    String content = String.valueOf(snapshot.get("content"));
    int changed = jdbc.update("""
        UPDATE studyflow_notes SET title=?,content=?,summary=?,word_count=?,version=version+1,
          updated_at=CURRENT_TIMESTAMP(3)
        WHERE id=? AND user_id=? AND version=?
        """, title, content, summarize(content), wordCount(content), id, userId, version);
    if (changed != 1) {
      throw versionConflict();
    }
    saveVersion(userId, Long.parseLong(id), version + 1, title, content, "RESTORE");
    return get(userId, id);
  }

  public List<Map<String, Object>> folders(long userId) {
    return jdbc.query("""
        SELECT id,parent_id,name FROM studyflow_note_folders
        WHERE user_id=? ORDER BY parent_id,sort_order,name
        """, (result, row) -> {
      Map<String, Object> folder = new LinkedHashMap<>();
      folder.put("id", String.valueOf(result.getLong("id")));
      folder.put("parentId", result.getObject("parent_id") == null
          ? null : String.valueOf(result.getLong("parent_id")));
      folder.put("name", result.getString("name"));
      return folder;
    }, userId);
  }

  @Transactional
  public Map<String, Object> saveFolder(long userId, String id, Map<String, Object> request) {
    String name = text(request, "name", "").strip();
    if (name.isBlank() || name.length() > 80) {
      throw ApiException.invalid("文件夹名称无效");
    }
    Long parentId = nullableId(request.get("parentId"));
    validateFolderParent(userId, id, parentId);

    if (id == null) {
      long folderId = insert("INSERT INTO studyflow_note_folders(user_id,parent_id,name) VALUES(?,?,?)",
          userId, parentId, name);
      return findFolderView(userId, String.valueOf(folderId));
    }

    int changed = jdbc.update("""
        UPDATE studyflow_note_folders
        SET name=?,parent_id=?,updated_at=CURRENT_TIMESTAMP(3)
        WHERE id=? AND user_id=?
        """, name, parentId, id, userId);
    if (changed != 1) {
      throw ApiException.missing();
    }
    return findFolderView(userId, id);
  }

  @Transactional
  public void deleteFolder(long userId, String id) {
    requireFolder(userId, Long.parseLong(id));
    jdbc.update("UPDATE studyflow_notes SET folder_id=NULL WHERE user_id=? AND folder_id=?",
        userId, id);
    jdbc.update("UPDATE studyflow_note_folders SET parent_id=NULL "
        + "WHERE user_id=? AND parent_id=?", userId, id);
    jdbc.update("DELETE FROM studyflow_note_folders WHERE user_id=? AND id=?", userId, id);
  }

  public List<Map<String, Object>> tags(long userId) {
    return jdbc.query("""
        SELECT t.id,t.name,COUNT(CASE WHEN n.deleted_at IS NULL THEN r.note_id END) AS note_count
        FROM studyflow_note_tags t
        LEFT JOIN studyflow_note_tag_relations r ON r.tag_id=t.id
        LEFT JOIN studyflow_notes n ON n.id=r.note_id
        WHERE t.user_id=?
        GROUP BY t.id,t.name ORDER BY t.name
        """, (result, row) -> Map.of(
            "id", String.valueOf(result.getLong("id")),
            "name", result.getString("name"),
            "noteCount", result.getLong("note_count")), userId);
  }

  @Transactional
  public Map<String, Object> saveTag(long userId, String id, Map<String, Object> request) {
    String name = text(request, "name", "").strip();
    if (name.isBlank() || name.length() > 40) {
      throw ApiException.invalid("标签名称无效");
    }

    String tagId = id;
    if (tagId == null) {
      tagId = String.valueOf(insert("INSERT INTO studyflow_note_tags(user_id,name) VALUES(?,?)",
          userId, name));
    } else if (jdbc.update("""
        UPDATE studyflow_note_tags SET name=?,updated_at=CURRENT_TIMESTAMP(3)
        WHERE id=? AND user_id=?
        """, name, tagId, userId) != 1) {
      throw ApiException.missing();
    }

    String selectedId = tagId;
    return tags(userId).stream().filter(tag -> tag.get("id").equals(selectedId))
        .findFirst().orElseThrow(ApiException::missing);
  }

  @Transactional
  public void deleteTag(long userId, String id) {
    jdbc.update("DELETE FROM studyflow_note_tags WHERE id=? AND user_id=?", id, userId);
  }

  public List<Map<String, Object>> versions(long userId, String id) {
    findNote(userId, id);
    return jdbc.query("""
        SELECT id,version_no,title_snapshot,content_snapshot,content_format,change_type,created_at
        FROM studyflow_note_versions WHERE note_id=? AND user_id=? ORDER BY version_no DESC
        """, (result, row) -> Map.of(
            "id", String.valueOf(result.getLong("id")),
            "version", result.getInt("version_no"),
            "title", result.getString("title_snapshot"),
            "content", result.getString("content_snapshot"),
            "contentFormat", result.getString("content_format"),
            "changeType", result.getString("change_type"),
            "createdAt", result.getTimestamp("created_at").toInstant().toString()), id, userId);
  }

  public Map<String, Object> statistics(long userId) {
    return Map.of(
        "all", count(userId, "deleted_at IS NULL"),
        "trash", count(userId, "deleted_at IS NOT NULL"),
        "favorite", count(userId, "deleted_at IS NULL AND is_favorite=TRUE"),
        "pinned", count(userId, "deleted_at IS NULL AND is_pinned=TRUE"));
  }

  public Map<String, Object> export(long userId, String id, String format) {
    String normalizedFormat = format.toLowerCase(Locale.ROOT);
    if (!Set.of("md", "txt").contains(normalizedFormat)) {
      throw ApiException.invalid("导出格式仅支持 Markdown 或 TXT");
    }
    Map<String, Object> note = get(userId, id);
    String content = String.valueOf(note.get("content"));
    if ("txt".equals(normalizedFormat)) {
      content = content.replaceAll("(?m)^#{1,6}\\s+", "");
    }
    return Map.of("filename", safeFilename(text(note, "title", "note")) + "." + normalizedFormat,
        "content", content);
  }

  private void appendFilter(StringBuilder where, List<Object> args, String filter, String id) {
    if ("folder".equals(filter)) {
      where.append(" AND n.folder_id=?");
      args.add(longId(id));
    } else if ("tag".equals(filter)) {
      where.append(" AND EXISTS (SELECT 1 FROM studyflow_note_tag_relations r ");
      where.append("WHERE r.note_id=n.id AND r.tag_id=?)");
      args.add(longId(id));
    } else if ("favorite".equals(filter)) {
      where.append(" AND n.is_favorite=TRUE");
    } else if ("pinned".equals(filter)) {
      where.append(" AND n.is_pinned=TRUE");
    } else if ("ai".equals(filter)) {
      where.append(" AND n.source_type IN ('AI_CHAT','AI_GENERATED')");
    } else if ("recent".equals(filter)) {
      where.append(" AND n.updated_at>=TIMESTAMPADD(DAY,-7,CURRENT_TIMESTAMP(3))");
    }
  }

  private String orderBy(String sort, boolean trash) {
    if (trash) {
      return "n.deleted_at DESC";
    }
    return switch (sort == null ? "updated" : sort) {
      case "created" -> "n.is_pinned DESC,n.created_at DESC";
      case "oldest" -> "n.is_pinned DESC,n.updated_at ASC";
      case "title" -> "n.is_pinned DESC,n.title ASC";
      default -> "n.is_pinned DESC,n.updated_at DESC";
    };
  }

  private Map<String, Object> findNote(long userId, String id) {
    return jdbc.query("""
        SELECT n.*,
          (SELECT GROUP_CONCAT(CAST(r.tag_id AS CHAR) SEPARATOR ',')
           FROM studyflow_note_tag_relations r WHERE r.note_id=n.id) AS tag_ids
        FROM studyflow_notes n WHERE n.id=? AND n.user_id=?
        """, this::detail, id, userId).stream().findFirst().orElseThrow(ApiException::missing);
  }

  private Map<String, Object> findFolderView(long userId, String id) {
    return folders(userId).stream().filter(folder -> folder.get("id").equals(id))
        .findFirst().orElseThrow(ApiException::missing);
  }

  private Map<String, Object> detail(ResultSet result, int row) throws SQLException {
    Map<String, Object> note = summary(result, row);
    note.put("content", result.getString("content"));
    note.put("sourceId", result.getString("source_id"));
    note.put("contentFormat", result.getString("content_format"));
    return note;
  }

  private Map<String, Object> summary(ResultSet result, int row) throws SQLException {
    Map<String, Object> note = new LinkedHashMap<>();
    note.put("id", String.valueOf(result.getLong("id")));
    note.put("title", result.getString("title"));
    note.put("summary", result.getString("summary"));
    note.put("favorite", result.getBoolean("is_favorite"));
    note.put("pinned", result.getBoolean("is_pinned"));
    note.put("version", result.getInt("version"));
    note.put("wordCount", result.getInt("word_count"));
    note.put("createdAt", result.getTimestamp("created_at").toInstant().toString());
    note.put("updatedAt", result.getTimestamp("updated_at").toInstant().toString());
    note.put("deletedAt", result.getTimestamp("deleted_at") == null
        ? null : result.getTimestamp("deleted_at").toInstant().toString());
    note.put("sourceType", result.getString("source_type"));
    note.put("folderId", result.getObject("folder_id") == null
        ? null : String.valueOf(result.getLong("folder_id")));
    String rawTagIds = result.getString("tag_ids");
    note.put("tags", rawTagIds == null || rawTagIds.isBlank()
        ? List.of() : Arrays.asList(rawTagIds.split(",")));
    return note;
  }

  private List<String> tagIds(long userId, String noteId) {
    return jdbc.query("""
        SELECT CAST(r.tag_id AS CHAR) FROM studyflow_note_tag_relations r
        JOIN studyflow_note_tags t ON t.id=r.tag_id
        JOIN studyflow_notes n ON n.id=r.note_id
        WHERE r.note_id=? AND n.user_id=? AND t.user_id=?
        """, (result, row) -> result.getString(1), noteId, userId, userId);
  }

  private void replaceTags(long userId, long noteId, List<?> tags) {
    jdbc.update("DELETE FROM studyflow_note_tag_relations WHERE note_id=?", noteId);
    Set<Long> uniqueTagIds = new HashSet<>();
    for (Object value : tags) {
      long tagId = longId(value);
      if (uniqueTagIds.add(tagId)) {
        jdbc.update("""
            INSERT INTO studyflow_note_tag_relations(note_id,tag_id)
            SELECT ?,id FROM studyflow_note_tags WHERE id=? AND user_id=?
            """, noteId, tagId, userId);
      }
    }
  }

  private void validateTags(long userId, List<?> tags) {
    if (tags.size() > MAX_TAGS_PER_NOTE) {
      throw ApiException.invalid("每篇笔记最多关联 20 个标签");
    }
    for (Object value : tags) {
      long tagId = longId(value);
      if (jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_note_tags WHERE id=? AND user_id=?",
          Long.class, tagId, userId) == 0) {
        throw ApiException.missing();
      }
    }
  }

  private void validateFolderParent(long userId, String folderId, Long parentId) {
    Set<Long> visited = new HashSet<>();
    Long cursor = parentId;
    int depth = 1;
    while (cursor != null) {
      if (folderId != null && cursor.equals(Long.valueOf(folderId))) {
        throw ApiException.invalid("不能将文件夹移动到自身子目录");
      }
      if (!visited.add(cursor)) {
        throw ApiException.invalid("文件夹层级存在循环引用");
      }
      if (depth++ > MAX_FOLDER_DEPTH) {
        throw ApiException.invalid("文件夹嵌套层级不能超过 8 层");
      }
      cursor = jdbc.query("SELECT parent_id FROM studyflow_note_folders WHERE id=? AND user_id=?",
          (result, row) -> result.getObject(1) == null ? null : result.getLong(1), cursor, userId)
          .stream().findFirst().orElseThrow(ApiException::missing);
    }
  }

  private void saveVersion(long userId, long noteId, int version, String title, String content,
      String changeType) {
    jdbc.update("""
        INSERT INTO studyflow_note_versions(note_id,user_id,version_no,title_snapshot,
          content_snapshot,content_format,change_type)
        VALUES(?,?,?,?,?,?,?)
        """, noteId, userId, version, title, content, "MARKDOWN", changeType);
    jdbc.update("""
        DELETE FROM studyflow_note_versions
        WHERE note_id=? AND id NOT IN (
          SELECT id FROM (
            SELECT id FROM studyflow_note_versions WHERE note_id=?
            ORDER BY version_no DESC LIMIT ?
          ) retained
        )
        """, noteId, noteId, MAX_VERSION_COUNT);
  }

  private void saveVersionIfDue(long userId, long noteId, int version, String title,
      String content) {
    Long recent = jdbc.queryForObject("""
        SELECT COUNT(*) FROM studyflow_note_versions
        WHERE note_id=? AND created_at>=TIMESTAMPADD(MINUTE,-5,CURRENT_TIMESTAMP(3))
        """, Long.class, noteId);
    if (recent == null || recent == 0) {
      saveVersion(userId, noteId, version, title, content, "UPDATE");
    }
  }

  private void requireFolder(long userId, long folderId) {
    if (jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_note_folders WHERE id=? AND user_id=?",
        Long.class, folderId, userId) == 0) {
      throw ApiException.missing();
    }
  }

  private long count(long userId, String condition) {
    return jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_notes WHERE user_id=? AND " + condition,
        Long.class, userId);
  }

  private long insert(String sql, Object... args) {
    KeyHolder key = new GeneratedKeyHolder();
    jdbc.update(connection -> {
      var statement = connection.prepareStatement(sql, new String[]{"id"});
      for (int index = 0; index < args.length; index++) {
        statement.setObject(index + 1, args[index]);
      }
      return statement;
    }, key);
    Number value = key.getKey();
    if (value == null) {
      throw new IllegalStateException("数据库未返回笔记主键");
    }
    return value.longValue();
  }

  private void validateNote(String title, String content) {
    if (title.isBlank() || title.length() > 200) {
      throw ApiException.invalid("笔记标题不能为空且不能超过 200 个字符");
    }
    if (content.length() > MAX_CONTENT_LENGTH) {
      throw ApiException.invalid("笔记正文不能超过 100 万字符");
    }
  }

  private void validateSource(long userId, String sourceType, String sourceId) {
    Set<String> sources = Set.of("MANUAL", "TEMPLATE", "AI_CHAT", "AI_GENERATED", "RECORDING",
        "OCR", "KNOWLEDGE_BASE", "SCHEDULED_TASK", "IMPORT");
    if (!sources.contains(sourceType)) {
      throw ApiException.invalid("笔记来源类型无效");
    }
    if ("OCR".equals(sourceType)) {
      if (sourceId == null || !sourceId.matches("[0-9a-fA-F-]{36}")
          || jdbc.queryForObject("""
              SELECT COUNT(*) FROM ocr_tasks
              WHERE user_id=? AND id=? AND file_id IS NOT NULL AND task_status='COMPLETED'
              """, Long.class, userId, sourceId) == 0) {
        throw ApiException.missing();
      }
    }
  }

  private String safeFilename(String value) {
    String name = value.replaceAll("[<>:/\\\\|?*]", "_")
        .replaceAll("\\p{Cntrl}", "_").strip();
    return name.isBlank() ? "note" : name.substring(0, Math.min(100, name.length()));
  }

  private static ApiException versionConflict() {
    return new ApiException(409, "NOTE_VERSION_CONFLICT", "笔记已有更新，请重新加载");
  }

  private static String summarize(String content) {
    String text = content.replaceAll("^[\\s#>*-]+", " ").replaceAll("\\s+", " ").trim();
    return text.substring(0, Math.min(500, text.length()));
  }

  private static int wordCount(String content) {
    return content.replaceAll("\\s", "").length();
  }

  private static String text(Map<String, Object> values, String key, String fallback) {
    Object value = values.get(key);
    return value == null ? fallback : String.valueOf(value);
  }

  private static Long nullableId(Object value) {
    if (value == null || String.valueOf(value).isBlank()) {
      return null;
    }
    return longId(value);
  }

  private static long longId(Object value) {
    try {
      return Long.parseLong(String.valueOf(value));
    } catch (NumberFormatException exception) {
      throw ApiException.invalid("ID 格式无效");
    }
  }

  private static List<?> listValue(Object value) {
    return value instanceof List<?> list ? list : List.of();
  }
}
