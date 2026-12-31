ALTER TABLE chat_messages ADD COLUMN generation_id VARCHAR(36) NULL;
ALTER TABLE chat_messages ADD COLUMN generation_started_at TIMESTAMP(3) NULL;
ALTER TABLE chat_messages ADD COLUMN web_sources TEXT NULL;
CREATE TABLE chat_tool_settings (
  user_id BIGINT PRIMARY KEY,
  optimizer_model_id VARCHAR(36) NULL,
  search_provider VARCHAR(32) NOT NULL,
  base_url VARCHAR(500) NOT NULL,
  encrypted_key TEXT NULL,
  enabled BOOLEAN NOT NULL DEFAULT FALSE,
  result_count INT NOT NULL DEFAULT 5,
  timeout_ms INT NOT NULL DEFAULT 8000,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(optimizer_model_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
