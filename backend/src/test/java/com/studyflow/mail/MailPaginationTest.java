package com.studyflow.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class MailPaginationTest {
  @Test
  void listsSentMessagesNewestFirstAndPaginatesWithinFolder() throws Exception {
    try (var db = new SingleConnectionDataSource("jdbc:h2:mem:mailPages;MODE=MySQL", true)) {
      var jdbc = new JdbcTemplate(db);
      jdbc.execute("CREATE TABLE studyflow_users (id BIGINT PRIMARY KEY)");
      var schema = new ClassPathResource("db/migration/V14__mail_module.sql");
      jdbc.execute(schema.getContentAsString(StandardCharsets.UTF_8)
          .replace(" CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci", ""));
      jdbc.update("INSERT INTO studyflow_users VALUES (1)");
      jdbc.update("""
          INSERT INTO studyflow_mail_accounts (id, user_id, provider, email, login_username, credential_encrypted,
            imap_host, imap_port, imap_encryption, smtp_host, smtp_port, smtp_encryption)
          VALUES (10, 1, 'custom', 'test@example.org', 'test', '', 'imap.example.org', 993, 'ssl', 'smtp.example.org', 465, 'ssl')
          """);
      jdbc.update("""
          INSERT INTO studyflow_mail_messages (id, user_id, account_id, folder_type, status, sent_at, is_starred) VALUES
            (11, 1, 10, 'SENT', 'SENT', '2026-01-02 12:00:00', TRUE),
            (12, 1, 10, 'SENT', 'SENT', '2026-01-01 12:00:00', FALSE),
            (13, 1, 10, 'INBOX', 'RECEIVED', NULL, FALSE)
          """);
      var service = new MailService(jdbc, new ObjectMapper(), null, null, null, null, "", ".");
      var sent = service.messages(1, "sent", "10", "", false, 1, 20);
      assertThat(sent.total()).isEqualTo(2);
      assertThat(sent.items()).extracting(MailViews.Message::id).containsExactly("11", "12");
      assertThat(sent.hasNext()).isFalse();

      var first = service.messages(1, "sent", "10", "", false, 1, 1);
      var second = service.messages(1, "sent", "10", "", false, 2, 1);
      assertThat(first.items()).extracting(MailViews.Message::id).containsExactly("11");
      assertThat(first.hasNext()).isTrue();
      assertThat(second.items()).extracting(MailViews.Message::id).containsExactly("12");
      assertThat(second.hasNext()).isFalse();
      assertThat(service.messages(1, "inbox", "10", "", false, 1, 20).items())
          .extracting(MailViews.Message::id).containsExactly("13");
      assertThat(service.messages(1, "flagged", "10", "", false, 1, 20).items())
          .extracting(MailViews.Message::id).containsExactly("11");
    }
  }
}
