package com.studyflow.notification;

import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import static org.junit.jupiter.api.Assertions.*;

class NotificationMigrationTest {
  @Test void migrateExistingReadMessageAndPreferences() throws Exception {
    try(var db=new SingleConnectionDataSource("jdbc:h2:mem:notificationMigration;MODE=MySQL",true)) {
      var jdbc=new JdbcTemplate(db);
      var root=Path.of("src/main/resources/db/migration");
      jdbc.execute("CREATE TABLE studyflow_users(id BIGINT PRIMARY KEY)");
      jdbc.execute("CREATE TABLE studyflow_user_preferences(user_id BIGINT PRIMARY KEY,notification_enabled BOOLEAN)");
      jdbc.execute(Files.readString(root.resolve("V5__scheduled_tasks.sql")).split(";")[3]);
      jdbc.execute(Files.readString(root.resolve("V14__mail_module.sql")).replace(" CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci",""));
      jdbc.update("INSERT INTO studyflow_users VALUES(123456789)");
      jdbc.update("INSERT INTO studyflow_user_preferences VALUES(123456789,FALSE)");
      jdbc.update("INSERT INTO studyflow_notifications(id,user_id,title,content,read_at) VALUES('legacy',123456789,'task','result',CURRENT_TIMESTAMP)");
      for(String sql:Files.readString(root.resolve("V19__unified_notifications.sql")).split(";")) if(!sql.isBlank()) jdbc.execute(sql);
      assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_notifications WHERE id='legacy' AND visible AND read_at IS NOT NULL AND deleted_at IS NULL",Integer.class));
      assertFalse(jdbc.queryForObject("SELECT notification_enabled FROM studyflow_user_preferences WHERE user_id=123456789",Boolean.class));
    }
  }
}
