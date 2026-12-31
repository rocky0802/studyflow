package com.studyflow;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import static org.junit.jupiter.api.Assertions.*;

class TaskChatMigrationTest {
  @Test void oldCompletedOnceIsNotReactivatedAndChatSettingsAreIsolated() throws Exception {
    try(var db=new SingleConnectionDataSource("jdbc:h2:mem:taskChatMigration;MODE=MySQL",true)) {
      var jdbc=new JdbcTemplate(db);
      var root=Path.of("src/main/resources/db/migration");
      jdbc.execute("CREATE TABLE studyflow_users(id BIGINT PRIMARY KEY)");
      jdbc.execute("CREATE TABLE ai_models(id VARCHAR(36) PRIMARY KEY)");
      jdbc.execute("CREATE TABLE chat_messages(id VARCHAR(36) PRIMARY KEY,content TEXT)");
      jdbc.update("INSERT INTO studyflow_users VALUES(123456789)");
      jdbc.update("INSERT INTO chat_messages VALUES('old','history')");
      var ddl=Files.readString(root.resolve("V5__scheduled_tasks.sql")).split(";");
      jdbc.execute(ddl[0]);jdbc.execute(ddl[1]);
      jdbc.update("INSERT INTO studyflow_scheduled_tasks(id,user_id,name,task_type,schedule_type,schedule_status,last_run_status) VALUES('t',123456789,'test','reminder','once','COMPLETED','SUCCESS')");
      for(String trigger:new String[]{"scheduled","retry","manual"})jdbc.update("INSERT INTO studyflow_task_execution_logs(id,task_id,user_id,task_name_snapshot,execution_id,started_at,trigger_type,execution_status) VALUES(?,'t',123456789,'test',?,CURRENT_TIMESTAMP,?,'SUCCESS')",trigger,trigger,trigger);
      for(String file:new String[]{"V21__scheduled_run_state.sql","V22__chat_tools.sql","V25__chat_reasoning_usage.sql"}){
        for(String sql:Files.readString(root.resolve(file)).replace(" CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci","").split(";"))if(!sql.isBlank())jdbc.execute(sql);
      }
      assertEquals(1,jdbc.queryForObject("SELECT run_count FROM studyflow_scheduled_tasks WHERE NOT enabled AND next_run_at IS NULL AND schedule_status='COMPLETED'",Integer.class));
      assertEquals("history",jdbc.queryForObject("SELECT content FROM chat_messages WHERE web_sources IS NULL AND generation_id IS NULL AND reasoning_effort IS NULL AND reasoning_tokens IS NULL",String.class));
      jdbc.update("INSERT INTO chat_tool_settings(user_id,search_provider,base_url) VALUES(123456789,'tavily','https://api.tavily.com')");
      assertFalse(jdbc.queryForObject("SELECT enabled FROM chat_tool_settings",Boolean.class));
      jdbc.update("DELETE FROM studyflow_users WHERE id=123456789");
      assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM chat_tool_settings",Integer.class));
    }
  }
}
