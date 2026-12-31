CREATE TABLE studyflow_attachments (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, original_filename VARCHAR(240) NOT NULL,
  storage_key VARCHAR(36) NOT NULL UNIQUE, mime_type VARCHAR(100) NOT NULL, file_extension VARCHAR(12) NOT NULL,
  file_size BIGINT NOT NULL, sha256 CHAR(64) NOT NULL, upload_status VARCHAR(16) NOT NULL,
  parse_status VARCHAR(16) NOT NULL, notice VARCHAR(300), created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  INDEX idx_attachment_cleanup(updated_at), INDEX idx_attachment_owner(user_id,created_at),
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE TABLE studyflow_message_attachments (
  message_id VARCHAR(36) NOT NULL, attachment_id VARCHAR(36) NOT NULL, ordinal_no INT NOT NULL,
  PRIMARY KEY(message_id,attachment_id),
  FOREIGN KEY(message_id) REFERENCES chat_messages(id) ON DELETE CASCADE,
  FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id)
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE TABLE studyflow_attachment_contents (
  attachment_id VARCHAR(36) NOT NULL, chunk_no INT NOT NULL, body TEXT NOT NULL,
  PRIMARY KEY(attachment_id,chunk_no), FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
