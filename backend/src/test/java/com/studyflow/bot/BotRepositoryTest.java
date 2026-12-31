package com.studyflow.bot;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BotRepositoryTest {
  @Test
  void systemPromptReturnsEmptyTextWhenPromptIsNullOrBotIsMissing() {
    JdbcDataSource dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:bot_prompt_" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    jdbc.execute("""
        CREATE TABLE studyflow_bots (
          id VARCHAR(36) PRIMARY KEY,
          system_prompt VARCHAR(2000),
          deleted_at TIMESTAMP NULL
        )
        """);
    jdbc.update("INSERT INTO studyflow_bots(id, system_prompt) VALUES ('empty-prompt', NULL)");
    jdbc.update("INSERT INTO studyflow_bots(id, system_prompt) VALUES ('custom-prompt', 'Answer briefly')");

    BotRepository repository = new BotRepository(jdbc);

    assertEquals("", repository.systemPrompt("empty-prompt"));
    assertEquals("", repository.systemPrompt("missing-bot"));
    assertEquals("Answer briefly", repository.systemPrompt("custom-prompt"));
    jdbc.execute("CREATE TABLE studyflow_bot_connections (bot_id VARCHAR(36), callback_key VARCHAR(64), app_secret_encrypted VARCHAR(128))");
    jdbc.update("INSERT INTO studyflow_bot_connections(bot_id) VALUES ('unconfigured')");
    assertNull(repository.secret("unconfigured", "app_secret_encrypted"));
    assertNull(repository.callbackKey("unconfigured"));
  }
}
