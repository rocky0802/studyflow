package com.studyflow;

import com.studyflow.common.ApiException;
import com.studyflow.notes.NotesService;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

final class NoteHistoryChecks {
  static void verify(JdbcTemplate db, long user) {
    var notes = new NotesService(db, event -> {});
    var sourceId=java.util.UUID.randomUUID().toString();
    assertEquals(404,assertThrows(ApiException.class,()->notes.create(user,Map.of("title","伪造来源","content","正文",
        "sourceType","OCR","sourceId",sourceId))).status());
    insertCompletedOcr(db,user,sourceId);
    var linked=notes.create(user,Map.of("title","OCR 来源","content","校对后的正文","sourceType","OCR","sourceId",sourceId));
    assertEquals(sourceId,linked.get("sourceId"));
    assertEquals(404,assertThrows(ApiException.class,()->notes.create(user==1?2:1,Map.of("title","跨用户来源",
        "content","正文","sourceType","OCR","sourceId",sourceId))).status());
    var before = notes.statistics(user);
    String id = notes.create(user, Map.of("title", "版本回归", "content", "初稿")).get("id").toString();
    assertEquals(2, notes.update(user,id,Map.of("content","二稿"),1).get("version"));
    assertEquals(409,assertThrows(ApiException.class,() -> notes.update(user,id,Map.of("content","旧稿"),1)).status());
    assertEquals(1,notes.versions(user,id).size());
    db.update("UPDATE studyflow_note_versions SET created_at=TIMESTAMPADD(MINUTE,-6,CURRENT_TIMESTAMP(3)) WHERE note_id=?",id);
    assertEquals(3,notes.update(user,id,Map.of("content","三稿"),2).get("version"));
    var history = notes.versions(user,id);
    assertEquals(List.of("UPDATE","CREATE"),history.stream().map(v -> v.get("changeType")).toList());
    assertEquals("三稿",history.get(0).get("content"));
    var restored = notes.restoreVersion(user,id,history.get(1).get("id").toString());
    assertEquals(4,restored.get("version"));
    assertEquals("初稿",restored.get("content"));
    assertEquals("RESTORE",notes.versions(user,id).get(0).get("changeType"));
    assertEquals(1L,notes.list(user,"recent",null,"版本回归",null,1,10,null).get("total"));
    notes.trash(user,id);
    assertEquals(before.get("all"),notes.statistics(user).get("all"));
    assertEquals(0L,notes.list(user,"recent",null,"版本回归",null,1,10,null).get("total"));
    assertEquals(1L,notes.list(user,"trash",null,"版本回归",null,1,10,null).get("total"));
    notes.restore(user,id);
    assertEquals(3,notes.versions(user,id).size());
  }

  static void insertCompletedOcr(JdbcTemplate db,long user,String taskId) {
    var fileId=java.util.UUID.randomUUID().toString();
    var now=java.sql.Timestamp.from(java.time.Instant.now());
    db.update("INSERT INTO ocr_files(id,user_id,filename,mime_type,size_bytes,width_px,height_px,image_bytes,created_at) VALUES(?,?,?,?,?,?,?,?,?)",
        fileId,user,"verified.png","image/png",1,1,1,new byte[]{0},now);
    db.update("""
        INSERT INTO ocr_tasks(id,user_id,file_id,request_key,engine_id,engine_name,model_name,provider_id,provider_name,
          revision,prompt_profile,mode_name,language_code,options_json,range_name,task_status,created_at,due_at,deadline_at,completed_at)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'COMPLETED',?,?,?,?)
        """,taskId,user,fileId,java.util.UUID.randomUUID().toString(),"model","Verified model","verified-model","provider",
        "Verified provider","revision","VISION","GENERAL","zh","[]","IMAGE",now,now,now,now);
  }
}
