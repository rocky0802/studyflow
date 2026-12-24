CREATE TABLE studyflow_bots (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  bot_code VARCHAR(64) NOT NULL,
  name VARCHAR(80) NOT NULL,
  description VARCHAR(500) NULL,
  protocol VARCHAR(30) NOT NULL,
  avatar_url VARCHAR(1024) NULL,
  model_id VARCHAR(36) NULL,
  system_prompt TEXT NULL,
  desired_state VARCHAR(20) NOT NULL DEFAULT 'STOPPED',
  actual_status VARCHAR(20) NOT NULL DEFAULT 'UNCONFIGURED',
  private_chat_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  group_chat_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  mention_required BOOLEAN NOT NULL DEFAULT TRUE,
  context_enabled BOOLEAN NOT NULL DEFAULT TRUE,
  context_max_messages INT NOT NULL DEFAULT 8,
  started_at TIMESTAMP(3) NULL,
  last_heartbeat_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  UNIQUE KEY uk_studyflow_bot_code(bot_code),
  INDEX idx_studyflow_bots_user(user_id,deleted_at,created_at),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY (model_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_bot_connections (
  id VARCHAR(36) PRIMARY KEY,
  bot_id VARCHAR(36) NOT NULL,
  app_id VARCHAR(128) NULL,
  app_secret_encrypted TEXT NULL,
  access_token_encrypted TEXT NULL,
  endpoint VARCHAR(500) NULL,
  connection_mode VARCHAR(24) NULL,
  external_bot_id VARCHAR(255) NULL,
  config_json JSON NULL,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_studyflow_bot_connection(bot_id),
  FOREIGN KEY (bot_id) REFERENCES studyflow_bots(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_bot_capabilities (
  id VARCHAR(36) PRIMARY KEY,
  bot_id VARCHAR(36) NOT NULL,
  capability_code VARCHAR(40) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT FALSE,
  config_json JSON NULL,
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_studyflow_bot_capability(bot_id,capability_code),
  FOREIGN KEY (bot_id) REFERENCES studyflow_bots(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_bot_messages (
  id VARCHAR(36) PRIMARY KEY,
  bot_id VARCHAR(36) NOT NULL,
  external_message_id VARCHAR(255) NULL,
  external_sender_id VARCHAR(255) NULL,
  external_group_id VARCHAR(255) NULL,
  direction VARCHAR(12) NOT NULL,
  chat_type VARCHAR(12) NOT NULL,
  content LONGTEXT NOT NULL,
  message_status VARCHAR(20) NOT NULL,
  model_id VARCHAR(36) NULL,
  input_tokens INT NULL,
  output_tokens INT NULL,
  latency_ms BIGINT NULL,
  error_code VARCHAR(80) NULL,
  error_message VARCHAR(500) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  completed_at TIMESTAMP(3) NULL,
  INDEX idx_studyflow_bot_messages_bot_time(bot_id,created_at),
  INDEX idx_studyflow_bot_messages_external(bot_id,external_message_id),
  FOREIGN KEY (bot_id) REFERENCES studyflow_bots(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_bot_logs (
  id VARCHAR(36) PRIMARY KEY,
  bot_id VARCHAR(36) NOT NULL,
  level VARCHAR(10) NOT NULL,
  event_type VARCHAR(40) NOT NULL,
  message VARCHAR(1000) NOT NULL,
  detail_json JSON NULL,
  trace_id VARCHAR(64) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_studyflow_bot_logs_bot_time(bot_id,created_at),
  FOREIGN KEY (bot_id) REFERENCES studyflow_bots(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
