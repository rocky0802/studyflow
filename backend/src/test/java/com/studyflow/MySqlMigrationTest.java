package com.studyflow;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.sql.*;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Uses disposable databases on an explicitly configured MySQL test server. */
@EnabledIfEnvironmentVariable(named = "STUDYFLOW_MYSQL_TEST_URL", matches = ".+")
class MySqlMigrationTest {
  private Connection admin;
  private String schema;
  private String url;
  private String username;
  private String password;
  private boolean created;

  @BeforeEach void createDatabase() throws Exception {
    String serverUrl = System.getenv("STUDYFLOW_MYSQL_TEST_URL");
    username = System.getenv().getOrDefault("STUDYFLOW_MYSQL_TEST_USERNAME", "root");
    password = System.getenv().getOrDefault("STUDYFLOW_MYSQL_TEST_PASSWORD", "");
    schema = "studyflow_migration_test_" + UUID.randomUUID().toString().replace("-", "");
    URI parsed = URI.create(serverUrl.substring("jdbc:".length()));
    assertEquals("mysql", parsed.getScheme());
    url = "jdbc:mysql://" + parsed.getRawAuthority() + "/" + schema
        + (parsed.getRawQuery() == null ? "" : "?" + parsed.getRawQuery());
    admin = DriverManager.getConnection(serverUrl, username, password);
    try (Statement statement = admin.createStatement()) {
      statement.execute("CREATE DATABASE `" + schema + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
      created = true;
    }
  }

  @AfterEach void dropDatabase() throws Exception {
    if (admin == null) return;
    try (Connection connection = admin) {
      if (created && schema.matches("studyflow_migration_test_[0-9a-f]{32}")) {
        try (Statement statement = connection.createStatement()) {
          statement.execute("DROP DATABASE `" + schema + "`");
        }
      }
    }
  }

  private Flyway flyway(String target) {
    return Flyway.configure().dataSource(url, username, password)
        .locations("classpath:db/migration").target(target).load();
  }

  @Test void freshDatabaseMigratesAndValidatesThroughLatestVersion() throws Exception {
    Flyway flyway = flyway("latest");
    assertEquals(flyway.info().pending().length, flyway.migrate().migrationsExecuted);
    assertTrue(flyway.validateWithResult().validationSuccessful);
    assertEquals(0, flyway.migrate().migrationsExecuted);
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (123456789,'New user','new@example.test')");
      statement.executeUpdate("INSERT INTO studyflow_user_id_registry(user_id) VALUES (123456789)");
      statement.executeUpdate("ALTER TABLE studyflow_notes MODIFY title VARCHAR(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL");
      statement.executeUpdate("INSERT INTO studyflow_notes(user_id,title,content) VALUES(123456789,'学习笔记','')");
      var db=new org.springframework.jdbc.core.JdbcTemplate(new org.springframework.jdbc.datasource.SingleConnectionDataSource(connection,true));
      var workspace=new com.studyflow.workspace.mapper.WorkspaceReadRepository(db);
      long end=System.currentTimeMillis()+86400000L;
      assertEquals("学习笔记",workspace.activities(123456789,0,end,5,0).get(0).title());
      var visits=new java.util.ArrayList<java.time.Instant>();
      workspace.visitEvents(123456789,0,end,(at,task)->visits.add(at));
      assertEquals(1,visits.size());
      NoteHistoryChecks.verify(db,123456789);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='studyflow_recordings' AND column_name IN ('user_id','audio_key','transcript_text','summary_text','points_text','task_id','note_id')",7);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='chat_messages' AND column_name IN ('generation_id','generation_started_at','web_sources','reasoning_effort','reasoning_tokens')",5);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='studyflow_scheduled_tasks' AND column_name IN ('run_count','retry_attempt','scheduled_for','claim_id','claimed_at')",5);
      SQLException emptyModel=assertThrows(SQLException.class,()->statement.executeUpdate("INSERT INTO studyflow_scheduled_tasks(id,user_id,name,task_type,schedule_type,model_id) VALUES('bad',123456789,'test','reminder','once','')"));
      assertEquals("23000",emptyModel.getSQLState());assertEquals(1452,emptyModel.getErrorCode());
      statement.executeUpdate("INSERT INTO studyflow_user_preferences(user_id,country,country_code,province,city,city_code,location_source,location_updated_at) VALUES (123456789,'中国','CN','云南省','昆明市','530100','GEOLOCATION',CURRENT_TIMESTAMP(3))");
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_preferences WHERE user_id=123456789 AND city='昆明市' AND timezone='Asia/Shanghai' AND encrypted_amap_key IS NULL", 1);
      assertCount(statement,"SELECT COUNT(*) FROM studyflow_user_preferences WHERE user_id=123456789 AND daily_study_goal_minutes=60 AND learning_revision=0 AND learning_memory_enabled=FALSE AND review_reminder_time='20:00' AND auto_generate_knowledge_points=FALSE AND auto_generate_review_suggestions=TRUE",1);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('user_memory','user_memory_summary')",2);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name IN ('studyflow_attachments','knowledge_document') AND column_name IN ('learning_points','points_status','points_attempt')",6);
      statement.executeUpdate("INSERT INTO studyflow_bots(id,user_id,bot_code,name,protocol) VALUES ('bot',123456789,'test','Test','onebot11')");
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='studyflow_bot_messages' AND column_name IN ('sender_name','event_at','reply_to_id')", 3);
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('studyflow_attachments','studyflow_message_attachments','studyflow_attachment_contents')", 3);
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('knowledge_base','knowledge_document','knowledge_chunk','knowledge_turn','knowledge_vector_cleanup','knowledge_retrieval_log')", 6);
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='knowledge_document' AND column_name='recovery_count'", 1);
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='knowledge_chunk' AND column_name IN ('token_count','content_hash')", 2);
      assertCount(statement, "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name IN ('learning_todo','learning_session','learning_interval','learning_daily_suggestion','learning_document_activity','learning_suggestion_todo')", 6);
      assertCount(statement,"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='studyflow_mail_accounts' AND column_name IN ('inbox_validity','inbox_watermark')",2);
      statement.executeUpdate("INSERT INTO studyflow_notifications(id,user_id,title,content,event_key) VALUES('first',123456789,'test','test','stable')");
      statement.executeUpdate("UPDATE studyflow_notifications SET deleted_at=CURRENT_TIMESTAMP WHERE id='first'");
      assertThrows(SQLException.class,()->statement.executeUpdate("INSERT INTO studyflow_notifications(id,user_id,title,content,event_key) VALUES('second',123456789,'test','test','stable')"));
    }
  }

  @Test void upgradeFromOriginalLearningMigrationPreservesPreferencesAndSummary() throws Exception {
    flyway("26").migrate();
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      assertCount(statement,"SELECT COUNT(*) FROM flyway_schema_history WHERE version='26' AND checksum=-87022701",1);
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (123456789,'Existing','existing@example.test')");
      statement.executeUpdate("INSERT INTO studyflow_user_preferences(user_id,daily_study_goal_minutes,learning_memory_enabled) VALUES(123456789,90,TRUE)");
      statement.executeUpdate("INSERT INTO user_memory_summary(user_id,summary) VALUES(123456789,'existing summary')");
      Flyway latest=flyway("latest");
      latest.migrate();
      assertTrue(latest.validateWithResult().validationSuccessful);
      assertCount(statement,"SELECT COUNT(*) FROM studyflow_user_preferences WHERE user_id=123456789 AND daily_study_goal_minutes=90 AND learning_memory_enabled=TRUE AND auto_generate_knowledge_points=FALSE AND learning_revision=0 AND chat_revision=0",1);
      assertCount(statement,"SELECT COUNT(*) FROM user_memory_summary WHERE user_id=123456789 AND summary='existing summary' AND last_attempt=0 AND created_at=updated_at",1);
    }
  }

  @Test void upgradeLearningPlansPreservesLegacyTasksAndIntervals() throws Exception {
    flyway("47").migrate();
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (1,'Existing','existing@example.test')");
      statement.executeUpdate("""
          INSERT INTO learning_todo(id,user_id,title,description,priority,status,scheduled_at,completed_at,source_type,source_id,created_at,updated_at)
          VALUES ('legacy-todo',1,'Existing task','','NORMAL','COMPLETED',1000,3000,'NOTE','legacy-note',1000,3000)
          """);
      statement.executeUpdate("INSERT INTO learning_interval(user_id,started_at,ended_at) VALUES(1,1000,3000)");
      Flyway latest = flyway("latest");
      latest.migrate();
      assertTrue(latest.validateWithResult().validationSuccessful);
      assertCount(statement, "SELECT COUNT(*) FROM flyway_schema_history WHERE version='48' AND success=TRUE", 1);
      assertCount(statement, """
          SELECT COUNT(*) FROM learning_todo WHERE id='legacy-todo' AND user_id=1 AND title='Existing task'
          AND status='COMPLETED' AND scheduled_at=1000 AND completed_at=3000 AND source_type='NOTE'
          AND source_id='legacy-note' AND origin='MANUAL' AND plan_id IS NULL AND deleted=FALSE
          """, 1);
      assertCount(statement, "SELECT COUNT(*) FROM learning_interval WHERE user_id=1 AND started_at=1000 AND ended_at=3000 AND todo_id IS NULL", 1);
      assertCount(statement, """
          SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()
          AND table_name IN ('learning_plan','learning_generation','learning_routine','learning_todo_resource')
          """, 4);
    }
  }

  @Test void upgradeBrowserSlotsPreservesDeviceIdsAndUnidentifiedSessions() throws Exception {
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("ALTER DATABASE CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
      flyway("37").migrate();
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email)"
          + " VALUES (1,'Existing','existing@example.test'),(2,'Other','other@example.test')");
      statement.executeUpdate("""
          INSERT INTO studyflow_user_sessions(id,user_id,token_hash,device_name,expires_at)
          VALUES ('unknown',1,REPEAT('a',64),'Old browser','2030-01-01'),
                 ('known',1,REPEAT('b',64),'Browser','2030-01-01')
          """);
      flyway("38").migrate();
      statement.executeUpdate("UPDATE studyflow_user_sessions SET device_id='browser-id' WHERE id='known'");
      flyway("41").migrate();

      assertCount(statement, "SELECT COUNT(*) FROM studyflow_login_devices", 1);
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_login_devices"
          + " WHERE id='known' AND user_id=1 AND device_id='browser-id'", 1);
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_sessions"
          + " WHERE id='unknown' AND device_id IS NULL AND revoked_at IS NULL AND token_hash=REPEAT('a',64)", 1);
      statement.executeUpdate("UPDATE studyflow_user_sessions SET revoked_at=CURRENT_TIMESTAMP(3) WHERE id='known'");
      statement.executeUpdate("""
          INSERT INTO studyflow_user_sessions(id,user_id,token_hash,device_name,expires_at,device_id)
          VALUES ('new-login',1,REPEAT('c',64),'Browser','2030-01-01','browser-id')
          """);
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_sessions WHERE user_id=1 AND device_id='browser-id'", 2);
      assertThrows(SQLException.class, () -> statement.executeUpdate(
          "INSERT INTO studyflow_login_devices(id,user_id,device_id) VALUES('duplicate',1,'browser-id')"));
      assertThrows(SQLException.class, () -> statement.executeUpdate("""
          INSERT INTO studyflow_user_sessions(id,user_id,token_hash,device_name,expires_at,device_id)
          VALUES ('wrong-owner',2,REPEAT('d',64),'Browser','2030-01-01','browser-id')
          """));
    }
  }

  @Test void legacyUpgradePreservesIdsForeignKeysAndSessionsAndBackfillsNames() throws Exception {
    flyway("1").migrate();
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (1,NULL,'null@example.test'),(2,'  ','blank@example.test'),(3,'Existing','named@example.test')");
      statement.executeUpdate("INSERT INTO ai_user_preferences(user_id) VALUES (1)");
      statement.executeUpdate("INSERT INTO ai_providers(id,user_id,name,provider_type,base_url,encrypted_key,endpoint_type) VALUES ('p',1,'Legacy','custom','https://example.test/v1','legacy-ciphertext','openai-responses')");
      statement.executeUpdate("INSERT INTO ai_models(id,provider_id,model_id,display_name,model_type) VALUES ('m','p','legacy-chat','Legacy','CHAT')");
      statement.executeUpdate("INSERT INTO chat_conversations(id,user_id,title) VALUES ('c',1,'Legacy')");
      statement.executeUpdate("INSERT INTO chat_messages(id,conversation_id,role,content,status) VALUES ('msg','c','user','question','completed')");
      statement.executeUpdate("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES ('legacy-token','null@example.test',DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 1 DAY)),('expired-token','blank@example.test',DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 1 DAY))");
      // Reproduce the old V2 failure without changing any existing user data.
      SQLException failure = assertThrows(SQLException.class,
          () -> statement.execute("ALTER TABLE studyflow_users MODIFY id BIGINT NOT NULL"));
      assertEquals(1833, failure.getErrorCode());
    }
    Flyway flyway = flyway("latest");
    assertEquals(flyway.info().pending().length, flyway.migrate().migrationsExecuted);
    assertTrue(flyway.validateWithResult().validationSuccessful);
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      try (ResultSet rows = statement.executeQuery("SELECT id,username FROM studyflow_users ORDER BY id")) {
        assertTrue(rows.next()); assertEquals(1, rows.getLong(1)); assertEquals("学流用户1", rows.getString(2));
        assertTrue(rows.next()); assertEquals(2, rows.getLong(1)); assertEquals("学流用户2", rows.getString(2));
        assertTrue(rows.next()); assertEquals(3, rows.getLong(1)); assertEquals("Existing", rows.getString(2));
        assertFalse(rows.next());
      }
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_id_registry", 3);
      assertCount(statement, "SELECT COUNT(*) FROM ai_user_preferences WHERE user_id=1 AND default_image_model_id IS NULL", 1);
      assertCount(statement,"SELECT COUNT(*) FROM ai_models m JOIN ai_providers p ON p.id=m.provider_id WHERE m.id='m' AND m.default_protocol='openai-responses' AND p.encrypted_key='legacy-ciphertext'",1);
      assertCount(statement,"SELECT COUNT(*) FROM chat_messages WHERE id='msg' AND message_type='TEXT' AND image_task_id IS NULL AND content='question'",1);
      assertCount(statement,"SELECT COUNT(*) FROM ai_image_tasks",0);
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_sessions WHERE user_id=1 AND token_hash=SHA2('legacy-token',256)", 1);
      assertCount(statement, "SELECT COUNT(*) FROM studyflow_user_sessions WHERE user_id=2", 0);
      assertThrows(SQLException.class, () -> statement.executeUpdate("INSERT INTO ai_user_preferences(user_id) VALUES (999)"));
      assertThrows(SQLException.class, () -> statement.executeUpdate("UPDATE studyflow_users SET username=NULL WHERE id=1"));
    }
  }

  private void assertCount(Statement statement, String sql, long expected) throws SQLException {
    try (ResultSet rows = statement.executeQuery(sql)) {
      assertTrue(rows.next()); assertEquals(expected, rows.getLong(1));
    }
  }
}
