package com.studyflow;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class IncidentMigrationTest {
  @Test void deviceBackfillKeepsPublicIdAndDoesNotInferOwnership() {
    try (var db = database("browser_slots")) {
      var jdbc = new JdbcTemplate(db);
      jdbc.execute("CREATE TABLE studyflow_users (id BIGINT PRIMARY KEY)");
      jdbc.execute("""
          CREATE TABLE studyflow_user_sessions (
            id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, user_agent VARCHAR(512),
            revoked_at TIMESTAMP(3)
          ) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci
          """);
      jdbc.update("INSERT INTO studyflow_users VALUES (1),(2)");
      jdbc.update("""
          INSERT INTO studyflow_user_sessions(id,user_id,user_agent)
          VALUES ('known',1,'same-agent'),('unknown',1,'same-agent')
          """);
      migrate(db, "V38__browser_device_slots.sql");
      jdbc.update("UPDATE studyflow_user_sessions SET device_id='browser-id' WHERE id='known'");
      migrate(db, "V40__stable_login_devices.sql");

      assertEquals(java.util.List.of("known"), jdbc.queryForList(
          "SELECT id FROM studyflow_login_devices WHERE user_id=1 AND device_id='browser-id'", String.class));
      assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_login_devices", Integer.class));
      assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_user_sessions"
          + " WHERE id='unknown' AND device_id IS NULL AND revoked_at IS NULL", Integer.class));
      jdbc.update("UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP WHERE id='known'");
      jdbc.update("INSERT INTO studyflow_user_sessions(id,user_id,device_id) VALUES('new-login',1,'browser-id')");
      assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_user_sessions"
          + " WHERE user_id=1 AND device_id='browser-id'", Integer.class));
      assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
          "INSERT INTO studyflow_user_sessions(id,user_id,device_id) VALUES('wrong-owner',2,'browser-id')"));
    }
  }

  @Test void catchUpBackfillClaimsOnlyMissingAutomaticSlots() {
    try (var db = database("historical_catch_up")) {
      var jdbc = new JdbcTemplate(db);
      jdbc.execute("CREATE TABLE studyflow_task_execution_logs (task_id VARCHAR(36) NOT NULL,"
          + " scheduled_at TIMESTAMP(3), execution_id VARCHAR(36) NOT NULL,"
          + " trigger_type VARCHAR(16) NOT NULL, retry_count INT NOT NULL, notification_id VARCHAR(36),"
          + " user_id BIGINT NOT NULL)");
      jdbc.update("""
          INSERT INTO studyflow_task_execution_logs
            (task_id,scheduled_at,execution_id,trigger_type,retry_count,user_id)
          VALUES
            ('t','2026-12-28 12:01:00','z-scheduled','scheduled',0,1),
            ('t','2026-12-28 12:01:00','a-catch-up','catch_up',0,1),
            ('t','2026-12-29 12:01:00','b-catch-up','catch_up',0,1),
            ('t','2026-12-29 12:01:00','c-catch-up','catch_up',0,1),
            ('t','2026-12-30 12:01:00','d-manual','manual',0,1),
            ('t',NULL,'e-catch-up','catch_up',0,1)
          """);
      migrate(db, "V39__scheduled_instances.sql");
      migrate(db, "V41__historical_catch_up_slots.sql");

      assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM studyflow_task_execution_logs", Integer.class));
      assertEquals(java.util.List.of("z-scheduled", "b-catch-up"), jdbc.queryForList(
          "SELECT logical_id FROM studyflow_task_instances ORDER BY scheduled_at", String.class));
    }
  }

  private static SingleConnectionDataSource database(String name) {
    return new SingleConnectionDataSource("jdbc:h2:mem:" + name + ";MODE=MySQL", "sa", "", true);
  }

  private static void migrate(SingleConnectionDataSource db, String migration) {
    new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + migration)).execute(db);
  }
}
