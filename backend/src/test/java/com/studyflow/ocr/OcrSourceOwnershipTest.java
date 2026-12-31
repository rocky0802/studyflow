package com.studyflow.ocr;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.studyflow.common.ApiException;
import com.studyflow.notes.NotesService;
import com.studyflow.user.UserProfileService;
import com.studyflow.workspace.mapper.WorkspaceReadRepository;
import com.studyflow.workspace.service.WorkspaceService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class OcrSourceOwnershipTest {
  @Test void notesRequireAnOwnedCompletedOcrTask() throws Exception {
    var source=new JdbcDataSource();
    source.setURL("jdbc:h2:mem:ocr_source_"+UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
    source.setUser("sa");
    var db=new JdbcTemplate(source);
    for(String statement:Files.readString(Path.of("src/main/resources/schema-h2.sql")).split(";"))
      if(!statement.isBlank())db.execute(statement);
    db.execute(Files.readString(Path.of("src/main/resources/db/migration/V6__notes_module.sql")).split(";")[0]);
    db.execute("CREATE TABLE studyflow_note_tags(id BIGINT AUTO_INCREMENT PRIMARY KEY,user_id BIGINT NOT NULL,name VARCHAR(40) NOT NULL)");
    db.execute("CREATE TABLE studyflow_note_tag_relations(id BIGINT AUTO_INCREMENT PRIMARY KEY,note_id BIGINT NOT NULL,tag_id BIGINT NOT NULL)");
    db.execute("""
        CREATE TABLE studyflow_note_versions(id BIGINT AUTO_INCREMENT PRIMARY KEY,note_id BIGINT NOT NULL,user_id BIGINT NOT NULL,
          version_no INT NOT NULL,title_snapshot VARCHAR(200) NOT NULL,content_snapshot CLOB NOT NULL,
          content_format VARCHAR(20) NOT NULL,change_type VARCHAR(30) NOT NULL,created_at TIMESTAMP(3) DEFAULT CURRENT_TIMESTAMP(3))
        """);
    db.update("INSERT INTO studyflow_users(id,email,provider) VALUES(1,'one@example.test','email'),(2,'two@example.test','email')");
    var notes=new NotesService(db,event->{});
    var task=UUID.randomUUID().toString();
    assertEquals(404,assertThrows(ApiException.class,()->notes.create(1,Map.of(
        "title","未归属 OCR","content","正文","sourceType","OCR","sourceId",task))).status());

    var file=UUID.randomUUID().toString();
    var now=Timestamp.from(Instant.now());
    db.update("""
        INSERT INTO ocr_files(id,user_id,filename,mime_type,size_bytes,width_px,height_px,image_bytes,created_at)
        VALUES(?,?,?,?,?,?,?,?,?)
        """,file,1,"verified.png","image/png",1,1,1,new byte[]{0},now);
    db.update("""
        INSERT INTO ocr_tasks(id,user_id,file_id,request_key,engine_id,engine_name,model_name,provider_id,provider_name,
          revision,prompt_profile,mode_name,language_code,options_json,range_name,task_status,created_at,due_at,deadline_at,completed_at)
        VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'COMPLETED',?,?,?,?)
        """,task,1,file,UUID.randomUUID().toString(),"model","Verified model","verified-model","provider",
        "Verified provider","revision","VISION","GENERAL","zh","[]","IMAGE",now,now,now,now);

    var saved=notes.create(1,Map.of("title","OCR 来源","content","校对后的正文","sourceType","OCR","sourceId",task));
    assertEquals(task,saved.get("sourceId"));
    assertEquals(404,assertThrows(ApiException.class,()->notes.create(2,Map.of(
        "title","跨用户 OCR","content","正文","sourceType","OCR","sourceId",task))).status());
    assertEquals(404,assertThrows(ApiException.class,()->notes.create(1,Map.of(
        "title","无图片 OCR","content","正文","sourceType","OCR","sourceId",UUID.randomUUID().toString()))).status());

    db.update("""
        INSERT INTO ocr_tasks(id,user_id,request_key,engine_id,engine_name,model_name,provider_id,provider_name,
          revision,prompt_profile,mode_name,language_code,options_json,range_name,task_status,created_at,due_at,deadline_at,completed_at)
        SELECT ?,user_id,?,engine_id,engine_name,model_name,provider_id,provider_name,revision,prompt_profile,
          mode_name,language_code,options_json,range_name,task_status,created_at,due_at,deadline_at,completed_at FROM ocr_tasks WHERE id=?
        """,UUID.randomUUID().toString(),UUID.randomUUID().toString(),task);
    var workspace=mock(WorkspaceService.class);
    when(workspace.studyTime(anyLong(),any(Instant.class))).thenReturn(new WorkspaceService.StudyTime(0,0,0,0));
    var profiles=new UserProfileService(null,db,null,mock(WorkspaceReadRepository.class),workspace);
    assertEquals(1,profiles.statistics(1).totalOcrRecords());
    assertEquals(0,profiles.statistics(2).totalOcrRecords());
  }
}
