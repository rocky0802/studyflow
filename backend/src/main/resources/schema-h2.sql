CREATE TABLE IF NOT EXISTS studyflow_users (
  id BIGINT PRIMARY KEY,
  username VARCHAR(80) NULL,
  email VARCHAR(255) NOT NULL,
  password_hash VARCHAR(255) NULL,
  avatar_url VARCHAR(1024) NULL,
  bio VARCHAR(200) NULL,
  email_verified TINYINT(1) NOT NULL DEFAULT 0,
  provider VARCHAR(30) NOT NULL DEFAULT 'email',
  provider_id VARCHAR(255) NULL,
  role VARCHAR(20) NOT NULL DEFAULT 'USER',
  status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  last_login_at TIMESTAMP(3) NULL,
  deleted_at TIMESTAMP(3) NULL,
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

CREATE TABLE IF NOT EXISTS studyflow_user_security_events (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  event_type VARCHAR(32) NOT NULL,
  device_name VARCHAR(160),
  masked_ip VARCHAR(64),
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_profile_security_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_profile_security_user_time ON studyflow_user_security_events(user_id,event_type,created_at);
CREATE TABLE IF NOT EXISTS studyflow_user_security_limits (
  user_id BIGINT NOT NULL,
  action VARCHAR(32) NOT NULL,
  window_until TIMESTAMP(3) NOT NULL,
  attempts INT NOT NULL,
  CONSTRAINT pk_profile_security_limit PRIMARY KEY(user_id,action),
  CONSTRAINT fk_profile_limit_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS studyflow_user_email_challenges (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  session_id VARCHAR(36) NOT NULL,
  purpose VARCHAR(16) NOT NULL,
  email VARCHAR(255) NOT NULL,
  code_hash VARCHAR(100) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  CONSTRAINT uk_profile_email_challenge UNIQUE(user_id,purpose),
  CONSTRAINT fk_profile_email_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS studyflow_user_exports (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  format VARCHAR(12) NOT NULL,
  payload BLOB NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  CONSTRAINT fk_profile_exports_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS idx_profile_exports_expiry ON studyflow_user_exports(expires_at);
CREATE TABLE IF NOT EXISTS studyflow_user_deletion_requests (
  user_id BIGINT PRIMARY KEY,
  id VARCHAR(36) NOT NULL UNIQUE,
  session_id VARCHAR(36) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  confirmed_at TIMESTAMP(3),
  CONSTRAINT fk_profile_deletion_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_user_id_registry (
  user_id BIGINT PRIMARY KEY,
  allocated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_user_id_registry_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS studyflow_user_sessions (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  token_hash CHAR(64) CHARACTER SET ascii NOT NULL,
  device_name VARCHAR(160) NOT NULL,
  user_agent VARCHAR(512) NULL,
  ip_address VARCHAR(64) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  last_active_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  expires_at TIMESTAMP(3) NOT NULL,
  revoked_at TIMESTAMP(3) NULL,
  UNIQUE KEY uk_user_session_token_hash(token_hash),
  INDEX idx_user_sessions_owner_activity(user_id, revoked_at, last_active_at),
  CONSTRAINT fk_user_sessions_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_user_learning_profiles (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  school VARCHAR(200) NULL, education_level VARCHAR(40) NULL, major VARCHAR(200) NULL, grade VARCHAR(80) NULL,
  learning_directions JSON NOT NULL, learning_goals JSON NOT NULL, goal_description VARCHAR(1000) NULL,
  daily_target_minutes SMALLINT UNSIGNED NULL, knowledge_level VARCHAR(40) NULL, learning_styles JSON NOT NULL,
  preferred_study_periods JSON NOT NULL, personalization_enabled TINYINT(1) NOT NULL DEFAULT 0,
  answer_detail VARCHAR(20) NOT NULL DEFAULT 'balanced', practical_examples TINYINT(1) NOT NULL DEFAULT 0,
  code_examples TINYINT(1) NOT NULL DEFAULT 0, review_questions TINYINT(1) NOT NULL DEFAULT 0,
  adaptive_difficulty TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_learning_profile(user_id),
  CONSTRAINT fk_user_learning_profile_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_user_preferences (
  id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL,
  theme VARCHAR(16) NOT NULL DEFAULT 'system', language VARCHAR(16) NOT NULL DEFAULT 'zh-CN',
  timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai', font_size SMALLINT UNSIGNED NOT NULL DEFAULT 14,
  default_model_id VARCHAR(36) NULL, notification_enabled TINYINT(1) NOT NULL DEFAULT 1,
  email_notification TINYINT(1) NOT NULL DEFAULT 1, qq_notification TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_preferences_user(user_id), INDEX idx_user_preferences_model(default_model_id),
  CONSTRAINT fk_user_preferences_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_user_bindings (
  id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL, platform VARCHAR(16) NOT NULL,
  app_id VARCHAR(128) NOT NULL DEFAULT '', external_user_id VARCHAR(255) NOT NULL, nickname VARCHAR(100) NULL,
  bound_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_binding_external(platform,app_id,external_user_id), UNIQUE KEY uk_user_binding_user_platform(user_id,platform),
  CONSTRAINT fk_user_bindings_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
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
);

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
);

ALTER TABLE studyflow_user_preferences ADD CONSTRAINT fk_user_preferences_model FOREIGN KEY(default_model_id) REFERENCES ai_models(id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS ai_user_preferences (
  user_id BIGINT PRIMARY KEY,
  default_chat_model_id VARCHAR(36) NULL,
  CONSTRAINT fk_ai_preferences_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ai_preferences_model FOREIGN KEY(default_chat_model_id) REFERENCES ai_models(id) ON DELETE SET NULL
);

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
);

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
);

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
);
