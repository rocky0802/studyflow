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
    assertEquals(6, flyway.migrate().migrationsExecuted);
    assertTrue(flyway.validateWithResult().validationSuccessful);
    assertEquals(0, flyway.migrate().migrationsExecuted);
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (123456789,'New user','new@example.test')");
      statement.executeUpdate("INSERT INTO studyflow_user_id_registry(user_id) VALUES (123456789)");
      statement.executeUpdate("INSERT INTO studyflow_bots(id,user_id,bot_code,name,protocol) VALUES ('bot',123456789,'test','Test','onebot11')");
    }
  }

  @Test void legacyUpgradePreservesIdsForeignKeysAndSessionsAndBackfillsNames() throws Exception {
    flyway("1").migrate();
    try (Connection connection = DriverManager.getConnection(url, username, password);
         Statement statement = connection.createStatement()) {
      statement.executeUpdate("INSERT INTO studyflow_users(id,username,email) VALUES (1,NULL,'null@example.test'),(2,'  ','blank@example.test'),(3,'Existing','named@example.test')");
      statement.executeUpdate("INSERT INTO ai_user_preferences(user_id) VALUES (1)");
      statement.executeUpdate("INSERT INTO studyflow_tokens(token,email,expires_at) VALUES ('legacy-token','null@example.test',DATE_ADD(CURRENT_TIMESTAMP,INTERVAL 1 DAY)),('expired-token','blank@example.test',DATE_SUB(CURRENT_TIMESTAMP,INTERVAL 1 DAY))");
      // Reproduce the old V2 failure without changing any existing user data.
      SQLException failure = assertThrows(SQLException.class,
          () -> statement.execute("ALTER TABLE studyflow_users MODIFY id BIGINT NOT NULL"));
      assertEquals(1833, failure.getErrorCode());
    }
    Flyway flyway = flyway("latest");
    assertEquals(5, flyway.migrate().migrationsExecuted);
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
      assertCount(statement, "SELECT COUNT(*) FROM ai_user_preferences WHERE user_id=1", 1);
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
