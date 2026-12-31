package com.studyflow.ocr;

import com.studyflow.common.ApiException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class OcrRepository {
  static final String ACTIVE="'PENDING','PROCESSING','RETRYING'";
  static final String JOIN=" FROM ocr_tasks t LEFT JOIN ocr_files f ON f.id=t.file_id AND f.user_id=t.user_id ";
  static final String SELECT="SELECT t.*,f.filename,f.size_bytes,f.width_px,f.height_px"+JOIN;
  private final JdbcTemplate db;
  OcrRepository(JdbcTemplate db) { this.db=db; }

  record Task(String id,long userId,String fileId,String requestKey,String retryOf,String engineId,String engineName,
      String modelName,String providerId,String providerName,String revision,String profile,String mode,String language,
      String options,String range,Double splitRatio,String status,int attempts,String errorCode,String errorMessage,String usage,
      Instant createdAt,Instant dueAt,Instant deadlineAt,Instant completedAt,String filename,long size,int width,int height) {
    boolean active() { return "PENDING".equals(status)||"PROCESSING".equals(status)||"RETRYING".equals(status); }
  }
  record Image(String name,String mime,byte[] bytes) {}
  record Result(String output,String original,String edited,int version) {}
  record StaleFile(String id,long user) {}

  private static final RowMapper<Task> TASK=(r,n)->new Task(r.getString("id"),r.getLong("user_id"),r.getString("file_id"),
      r.getString("request_key"),r.getString("retry_of"),r.getString("engine_id"),r.getString("engine_name"),r.getString("model_name"),
      r.getString("provider_id"),r.getString("provider_name"),r.getString("revision"),r.getString("prompt_profile"),
      r.getString("mode_name"),r.getString("language_code"),r.getString("options_json"),r.getString("range_name"),
      r.getObject("split_ratio",Double.class),r.getString("task_status"),r.getInt("attempts"),r.getString("error_code"),r.getString("error_message"),r.getString("usage_json"),
      r.getTimestamp("created_at").toInstant(),r.getTimestamp("due_at").toInstant(),r.getTimestamp("deadline_at").toInstant(),
      r.getTimestamp("completed_at")==null?null:r.getTimestamp("completed_at").toInstant(),r.getString("filename"),
      r.getLong("size_bytes"),r.getInt("width_px"),r.getInt("height_px"));

  void lock(long user) {
    if(!lockExistingUser(user))throw ApiException.missing();
  }
  boolean lockExistingUser(long user) {
    return !db.query("SELECT id FROM studyflow_users WHERE id=? FOR UPDATE",(r,n)->r.getLong(1),user).isEmpty();
  }
  Optional<Task> byKey(long user,String key) { return tasks("WHERE t.user_id=? AND t.request_key=?",user,key).stream().findFirst(); }
  Task task(long user,String id) {
    return tasks("WHERE t.user_id=? AND t.id=?",user,id).stream().findFirst().orElseThrow(ApiException::missing);
  }
  List<Task> tasks(String clause,Object... args) { return db.query(SELECT+clause,TASK,args); }
  long count(String sql,Object... args) { return db.queryForObject(sql,Long.class,args); }
  void insert(Task t) {
    db.update("""
        INSERT INTO ocr_tasks(id,user_id,file_id,request_key,retry_of,engine_id,engine_name,model_name,provider_id,provider_name,
        revision,prompt_profile,mode_name,language_code,options_json,range_name,split_ratio,task_status,created_at,due_at,deadline_at)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'PENDING',?,?,?)
        """,t.id,t.userId,t.fileId,t.requestKey,t.retryOf,t.engineId,t.engineName,t.modelName,t.providerId,t.providerName,
        t.revision,t.profile,t.mode,t.language,t.options,t.range,t.splitRatio,ts(t.createdAt),ts(t.dueAt),ts(t.deadlineAt));
  }
  Image image(long user,String id) {
    return db.query("SELECT filename,mime_type,image_bytes FROM ocr_files WHERE user_id=? AND id=?",
        (r,n)->new Image(r.getString(1),r.getString(2),r.getBytes(3)),user,id).stream().findFirst().orElseThrow(ApiException::missing);
  }
  void insertImage(long user,String id,String name,String mime,int width,int height,byte[] content,Instant created) {
    db.update("""
        INSERT INTO ocr_files(id,user_id,filename,mime_type,size_bytes,width_px,height_px,image_bytes,created_at)
        VALUES(?,?,?,?,?,?,?,?,?)
        """,id,user,name,mime,content.length,width,height,content,ts(created));
  }
  List<StaleFile> staleFiles(Instant before) {
    return db.query("""
        SELECT id,user_id FROM ocr_files f WHERE retained=FALSE AND created_at<?
          AND NOT EXISTS (SELECT 1 FROM ocr_tasks t WHERE t.file_id=f.id) LIMIT 40
        """,(r,n)->new StaleFile(r.getString(1),r.getLong(2)),ts(before));
  }
  void cleanUpload(StaleFile file,Instant before) {
    db.update("""
        DELETE FROM ocr_files WHERE id=? AND user_id=? AND retained=FALSE AND created_at<?
          AND NOT EXISTS (SELECT 1 FROM ocr_tasks WHERE file_id=?)
        """,file.id(),file.user(),ts(before),file.id());
  }
  Result result(long user,String id) {
    return db.query("""
        SELECT original_output,original_result,edited_result,version_no FROM ocr_results r
        JOIN ocr_tasks t ON t.id=r.task_id WHERE t.user_id=? AND t.id=? AND t.file_id IS NOT NULL AND t.task_status='COMPLETED'
        """,(r,n)->new Result(r.getString(1),r.getString(2),r.getString(3),r.getInt(4)),user,id).stream().findFirst().orElseThrow(ApiException::missing);
  }
  void insertResult(String id,String output,String result) {
    db.update("INSERT INTO ocr_results(task_id,original_output,original_result) VALUES(?,?,?)",id,output,result);
  }
  boolean editResult(String id,int version,String edited) {
    return db.update("UPDATE ocr_results SET edited_result=?,version_no=version_no+1 WHERE task_id=? AND version_no=?",
        edited,id,version)==1;
  }
  List<OcrService.HistoryEngine> historyEngines(long user) {
    return db.query("""
        SELECT engine_id,MAX(engine_name) AS engine_name FROM ocr_tasks WHERE user_id=? AND file_id IS NOT NULL
        GROUP BY engine_id ORDER BY engine_name,engine_id
        """,(r,n)->new OcrService.HistoryEngine(r.getString(1),r.getString(2)),user);
  }
  void removeTask(long user,String id,String file,boolean deleteSource) {
    db.update("DELETE FROM ocr_tasks WHERE user_id=? AND id=?",user,id);
    db.update("UPDATE ocr_files SET retained=? WHERE user_id=? AND id=?",!deleteSource,user,file);
    if(deleteSource)db.update("""
        DELETE FROM ocr_files WHERE user_id=? AND id=? AND NOT EXISTS (SELECT 1 FROM ocr_tasks WHERE file_id=?)
        """,user,file,file);
  }
  void cancel(long user,String id,Instant now) {
    db.update("UPDATE ocr_tasks SET task_status='CANCELED',completed_at=? WHERE user_id=? AND id=? AND task_status IN ("+ACTIVE+")",
        ts(now),user,id);
  }
  void expire(Instant now) {
    db.update("""
        UPDATE ocr_tasks SET error_code=CASE WHEN task_status='PROCESSING' THEN 'OCR_EXECUTION_UNCERTAIN' ELSE 'OCR_DEADLINE' END,
          error_message=CASE WHEN task_status='PROCESSING' THEN '识别超时或执行中断，供应商可能已处理，未自动重发'
            ELSE '识别任务已达到总时限' END,task_status='FAILED',completed_at=?
        WHERE task_status IN ("""+ACTIVE+") AND deadline_at<=?",ts(now),ts(now));
  }
  List<String> processingIds(java.util.Set<String> ids) {
    return db.queryForList("SELECT id FROM ocr_tasks WHERE task_status='PROCESSING' AND id IN ("
        +String.join(",",java.util.Collections.nCopies(ids.size(),"?"))+")",String.class,ids.toArray());
  }
  boolean claim(Task t,Instant now) {
    return db.update("""
        UPDATE ocr_tasks SET task_status='PROCESSING',attempts=attempts+1,error_code=NULL,error_message=NULL
        WHERE id=? AND task_status IN ('PENDING','RETRYING') AND due_at<=? AND deadline_at>?
        """,t.id,ts(now),ts(now))==1;
  }
  boolean finish(Task t,String status,String code,String message,String usage,Instant now) {
    return db.update("""
        UPDATE ocr_tasks SET task_status=?,error_code=?,error_message=?,usage_json=?,completed_at=?
        WHERE id=? AND task_status='PROCESSING' AND deadline_at>?
        """,status,code,message,usage,ts(now),t.id,ts(now))==1;
  }
  void scheduleRetry(String id,String code,String message,Instant due,Instant now) {
    db.update("""
        UPDATE ocr_tasks SET task_status='RETRYING',due_at=?,error_code=?,error_message=?
        WHERE id=? AND task_status='PROCESSING' AND deadline_at>?
        """,ts(due),code,message,id,ts(now));
  }
  static Timestamp ts(Instant instant) { return Timestamp.from(instant); }
}
