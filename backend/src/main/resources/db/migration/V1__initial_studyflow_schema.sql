CREATE TABLE IF NOT EXISTS studyflow_users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(80) NULL,
  email VARCHAR(255) NOT NULL,
  password_hash VARCHAR(255) NULL,
  provider VARCHAR(30) NOT NULL DEFAULT 'email',
  provider_id VARCHAR(255) NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_studyflow_email (email),
  UNIQUE KEY uk_studyflow_provider (provider, provider_id)
);

CREATE TABLE IF NOT EXISTS studyflow_tokens (
  token VARCHAR(128) PRIMARY KEY,
  email VARCHAR(255) NOT NULL,
  expires_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  INDEX idx_studyflow_tokens_email (email),
  INDEX idx_studyflow_tokens_expiry (expires_at)
);

CREATE TABLE IF NOT EXISTS ai_providers (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  name VARCHAR(100) NOT NULL,
  provider_type VARCHAR(40) NOT NULL,
  base_url VARCHAR(500) NOT NULL,
  encrypted_key TEXT NULL,
  endpoint_type VARCHAR(40) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  timeout_ms INT NOT NULL DEFAULT 30000,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_ai_providers_user (user_id),
  CONSTRAINT fk_ai_providers_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS ai_models (
  id VARCHAR(36) PRIMARY KEY,
  provider_id VARCHAR(36) NOT NULL,
  model_id VARCHAR(200) NOT NULL,
  display_name VARCHAR(200) NOT NULL,
  model_type VARCHAR(20) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  supports_streaming BOOLEAN NULL,
  supports_vision BOOLEAN NULL,
  supports_tools BOOLEAN NULL,
  supports_reasoning BOOLEAN NULL,
  context_window INT NULL,
  max_output_tokens INT NULL,
  temperature DOUBLE NULL,
  top_p DOUBLE NULL,
  sort_order INT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_ai_models_provider_model(provider_id,model_id),
  INDEX idx_ai_models_provider(provider_id),
  CONSTRAINT fk_ai_models_provider FOREIGN KEY(provider_id) REFERENCES ai_providers(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS ai_user_preferences (
  user_id BIGINT PRIMARY KEY,
  default_chat_model_id VARCHAR(36) NULL,
  CONSTRAINT fk_ai_preferences_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_preferences_model FOREIGN KEY(default_chat_model_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS ai_model_test_logs (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  provider_id VARCHAR(36) NULL,
  model_config_id VARCHAR(36) NULL,
  success BOOLEAN NOT NULL,
  http_status INT NULL,
  latency_ms BIGINT NOT NULL,
  model_name VARCHAR(200) NULL,
  error_type VARCHAR(80) NULL,
  error_message VARCHAR(500) NULL,
  tested_at TIMESTAMP(3) NOT NULL,
  INDEX idx_ai_tests_user_time(user_id,tested_at),
  CONSTRAINT fk_ai_tests_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_tests_provider FOREIGN KEY(provider_id) REFERENCES ai_providers(id) ON DELETE SET NULL,
  CONSTRAINT fk_ai_tests_model FOREIGN KEY(model_config_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS chat_conversations (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL,
  model_config_id VARCHAR(36) NULL,
  system_prompt TEXT NULL,
  pinned BOOLEAN NOT NULL DEFAULT FALSE,
  head_message_id VARCHAR(36) NULL,
  active_job_id VARCHAR(36) NULL,
  active_since TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_chat_conversations_user_updated(user_id,pinned,updated_at),
  CONSTRAINT fk_chat_conversations_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_chat_conversations_model FOREIGN KEY(model_config_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS chat_messages (
  id VARCHAR(36) PRIMARY KEY,
  conversation_id VARCHAR(36) NOT NULL,
  parent_message_id VARCHAR(36) NULL,
  role VARCHAR(20) NOT NULL,
  content LONGTEXT NOT NULL,
  reasoning_content LONGTEXT NULL,
  model_config_id VARCHAR(36) NULL,
  model_name VARCHAR(200) NULL,
  status VARCHAR(20) NOT NULL,
  prompt_tokens INT NULL,
  completion_tokens INT NULL,
  total_tokens INT NULL,
  error_message VARCHAR(500) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_chat_messages_conversation_time(conversation_id,created_at),
  INDEX idx_chat_messages_parent(parent_message_id),
  CONSTRAINT fk_chat_messages_conversation FOREIGN KEY(conversation_id) REFERENCES chat_conversations(id) ON DELETE CASCADE,
  CONSTRAINT fk_chat_messages_model FOREIGN KEY(model_config_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
