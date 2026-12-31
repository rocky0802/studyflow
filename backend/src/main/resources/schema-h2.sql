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

CREATE TABLE IF NOT EXISTS studyflow_login_devices (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  user_id BIGINT NOT NULL,
  device_id VARCHAR(36) NOT NULL,
  CONSTRAINT uk_login_device_owner UNIQUE (user_id,device_id),
  CONSTRAINT fk_login_device_owner FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_user_sessions (
  device_id VARCHAR(36) NULL,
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
  INDEX idx_session_device(user_id,device_id),
  CONSTRAINT fk_session_device FOREIGN KEY (user_id,device_id) REFERENCES studyflow_login_devices(user_id,device_id) ON DELETE CASCADE,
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
  daily_study_goal_minutes SMALLINT NOT NULL DEFAULT 60, teaching_style VARCHAR(24) NOT NULL DEFAULT 'step-by-step',
  summary_detail_level VARCHAR(16) NOT NULL DEFAULT 'balanced', knowledge_output_format VARCHAR(24) NOT NULL DEFAULT 'outline',
  review_reminder_time VARCHAR(5) NOT NULL DEFAULT '20:00', auto_generate_knowledge_points BOOLEAN NOT NULL DEFAULT FALSE,
  auto_generate_review_suggestions BOOLEAN NOT NULL DEFAULT TRUE, learning_revision BIGINT NOT NULL DEFAULT 0,
  learning_memory_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  chat_send_shortcut VARCHAR(16) NOT NULL DEFAULT 'enter',
  chat_streaming BOOLEAN NOT NULL DEFAULT TRUE,
  chat_auto_title BOOLEAN NOT NULL DEFAULT TRUE,
  chat_markdown BOOLEAN NOT NULL DEFAULT TRUE,
  chat_math BOOLEAN NOT NULL DEFAULT TRUE,
  chat_code_highlight BOOLEAN NOT NULL DEFAULT TRUE,
  chat_show_model BOOLEAN NOT NULL DEFAULT TRUE,
  chat_show_tokens BOOLEAN NOT NULL DEFAULT FALSE,
  chat_show_latency BOOLEAN NOT NULL DEFAULT FALSE,
  chat_system_prompt VARCHAR(8000) NOT NULL DEFAULT '',
  chat_temperature DECIMAL(3,2) NULL,
  chat_top_p DECIMAL(3,2) NULL,
  chat_context_window INT NULL,
  chat_max_output_tokens INT NULL,
  chat_context_strategy VARCHAR(16) NOT NULL DEFAULT 'balanced',
  chat_revision BIGINT NOT NULL DEFAULT 0,
  id BIGINT PRIMARY KEY AUTO_INCREMENT, user_id BIGINT NOT NULL,
  theme VARCHAR(16) NOT NULL DEFAULT 'system', language VARCHAR(16) NOT NULL DEFAULT 'zh-CN',
  timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai', font_size SMALLINT UNSIGNED NOT NULL DEFAULT 14,
  default_model_id VARCHAR(36) NULL, notification_enabled TINYINT(1) NOT NULL DEFAULT 1,
  email_notification TINYINT(1) NOT NULL DEFAULT 1, qq_notification TINYINT(1) NOT NULL DEFAULT 0,
    country VARCHAR(120) NULL, country_code VARCHAR(8) NULL, province VARCHAR(120) NULL, city VARCHAR(120) NULL,
  city_code VARCHAR(64) NULL, location_source VARCHAR(16) NULL, location_updated_at TIMESTAMP(3) NULL,
  encrypted_amap_key VARCHAR(512) NULL,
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
  default_headers TEXT,
  endpoint_type VARCHAR(40) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  timeout_ms INT NOT NULL DEFAULT 30000,
  request_settings TEXT,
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
  default_protocol VARCHAR(48), routing TEXT, test_status VARCHAR(24), last_test_at TIMESTAMP(3), last_test_error VARCHAR(500),
  reasoning_probe TEXT, probe_revision BIGINT NOT NULL DEFAULT 0,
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
  default_image_model_id VARCHAR(36) NULL,
  default_vision_model_id VARCHAR(36),
  default_embedding_model_id VARCHAR(36),
  default_rerank_model_id VARCHAR(36),
  default_asr_model_id VARCHAR(36),
  default_ocr_model_id VARCHAR(36),
  FOREIGN KEY (default_vision_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  FOREIGN KEY (default_embedding_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  FOREIGN KEY (default_rerank_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  FOREIGN KEY (default_asr_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  FOREIGN KEY (default_ocr_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  CONSTRAINT fk_ai_preferences_image_model FOREIGN KEY(default_image_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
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
  generation_id VARCHAR(36), generation_started_at TIMESTAMP(3), web_sources TEXT, web_search_notice VARCHAR(512),
  id VARCHAR(36) PRIMARY KEY,
  conversation_id VARCHAR(36) NOT NULL,
  parent_message_id VARCHAR(36) NULL,
  message_type VARCHAR(12) NOT NULL DEFAULT 'TEXT', image_task_id VARCHAR(36),
  role VARCHAR(20) NOT NULL,
  content LONGTEXT NOT NULL,
  reasoning_content LONGTEXT NULL,
  reasoning_effort VARCHAR(16),
  request_model_id VARCHAR(255), request_protocol VARCHAR(64), reasoning_parameters TEXT,
  first_text_ms BIGINT, elapsed_ms BIGINT,
  reasoning_tokens INT,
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
CREATE TABLE IF NOT EXISTS chat_tool_settings (
  user_id BIGINT PRIMARY KEY, optimizer_model_id VARCHAR(36), search_provider VARCHAR(32) NOT NULL,
  base_url VARCHAR(500) NOT NULL, encrypted_key TEXT, enabled BOOLEAN NOT NULL DEFAULT FALSE,
  result_count INT NOT NULL DEFAULT 5, timeout_ms INT NOT NULL DEFAULT 8000,
  optimizer_style VARCHAR(16) NOT NULL DEFAULT 'SMART', search_depth VARCHAR(16) NOT NULL DEFAULT 'basic',
  language VARCHAR(16) NOT NULL DEFAULT 'all', safe_search INT NOT NULL DEFAULT 1,
  time_range VARCHAR(16) NOT NULL DEFAULT 'all', degrade_on_failure BOOLEAN NOT NULL DEFAULT TRUE,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(optimizer_model_id) REFERENCES ai_models(id) ON DELETE SET NULL
);

CREATE TABLE ai_image_tasks (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id VARCHAR(36),
  model_config_id VARCHAR(36), model_name VARCHAR(200) NOT NULL, protocol VARCHAR(48) NOT NULL,
  endpoint VARCHAR(768) NOT NULL, prompt TEXT NOT NULL, parameters_json TEXT NOT NULL,
  status VARCHAR(16) NOT NULL, error_code VARCHAR(80), error_message VARCHAR(500),
  result_json TEXT, latency_ms BIGINT, test_request BOOLEAN NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), expires_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(conversation_id) REFERENCES chat_conversations(id) ON DELETE CASCADE,
  FOREIGN KEY(model_config_id) REFERENCES ai_models(id) ON DELETE SET NULL
);
CREATE TABLE studyflow_attachments (
  learning_points TEXT, points_status VARCHAR(16), points_attempt BIGINT,
  generated_image BOOLEAN NOT NULL DEFAULT FALSE,
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, original_filename VARCHAR(240) NOT NULL,
  storage_key VARCHAR(36) NOT NULL UNIQUE, mime_type VARCHAR(100) NOT NULL, file_extension VARCHAR(12) NOT NULL,
  file_size BIGINT NOT NULL, sha256 CHAR(64) NOT NULL, upload_status VARCHAR(16) NOT NULL,
  parse_status VARCHAR(16) NOT NULL, notice VARCHAR(300), created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE studyflow_message_attachments (
  message_id VARCHAR(36) NOT NULL, attachment_id VARCHAR(36) NOT NULL, ordinal_no INT NOT NULL,
  PRIMARY KEY(message_id,attachment_id), FOREIGN KEY(message_id) REFERENCES chat_messages(id) ON DELETE CASCADE,
  FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id)
);
CREATE TABLE studyflow_attachment_contents (
  attachment_id VARCHAR(36) NOT NULL, chunk_no INT NOT NULL, body TEXT NOT NULL,
  PRIMARY KEY(attachment_id,chunk_no), FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id) ON DELETE CASCADE
);
CREATE TABLE knowledge_base (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, name VARCHAR(80) NOT NULL,
  description VARCHAR(500) NOT NULL, category VARCHAR(40) NOT NULL, icon VARCHAR(20) NOT NULL,
  tags VARCHAR(500) NOT NULL, pinned BOOLEAN NOT NULL, embedding_model_id VARCHAR(36) NOT NULL,
  rerank_model_id VARCHAR(36) NOT NULL, chat_model_id VARCHAR(36) NOT NULL,
  chunk_size INT NOT NULL, chunk_overlap INT NOT NULL, split_strategy VARCHAR(20) NOT NULL,
  top_k INT NOT NULL, similarity_threshold DOUBLE, strategy VARCHAR(20) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX kb_owner ON knowledge_base(user_id,pinned,updated_at);

CREATE TABLE knowledge_document (
  recovery_count INT NOT NULL DEFAULT 0,
  learning_points TEXT, points_status VARCHAR(16), points_attempt BIGINT,
  id VARCHAR(36) PRIMARY KEY, knowledge_base_id VARCHAR(36) NOT NULL, user_id BIGINT NOT NULL,
  attachment_id VARCHAR(36) NOT NULL, name VARCHAR(240) NOT NULL, source_type VARCHAR(24) NOT NULL,
  source_id VARCHAR(64), file_type VARCHAR(12) NOT NULL, mime_type VARCHAR(100) NOT NULL,
  file_size BIGINT NOT NULL, content_hash CHAR(64) NOT NULL, extracted_text MEDIUMTEXT,
  parsed BOOLEAN NOT NULL, reparse BOOLEAN NOT NULL, scan_pdf BOOLEAN NOT NULL, status VARCHAR(20) NOT NULL, progress INT NOT NULL, chunk_count INT NOT NULL,
  index_version VARCHAR(36) NOT NULL, collection_name VARCHAR(100), model_key VARCHAR(64), dimension INT,
  error_message VARCHAR(500), notice VARCHAR(500), lease_until TIMESTAMP(3), batch_id VARCHAR(36),
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  UNIQUE(knowledge_base_id,content_hash), UNIQUE(index_version),
  FOREIGN KEY(knowledge_base_id) REFERENCES knowledge_base(id) ON DELETE CASCADE,
  FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id)
);
CREATE INDEX kd_owner ON knowledge_document(user_id,knowledge_base_id,created_at);
CREATE INDEX kd_work ON knowledge_document(status,lease_until,updated_at);
CREATE INDEX kd_attachment ON knowledge_document(attachment_id);

CREATE TABLE knowledge_chunk (
  token_count INT, content_hash CHAR(64),
  id VARCHAR(36) PRIMARY KEY, document_id VARCHAR(36) NOT NULL, knowledge_base_id VARCHAR(36) NOT NULL,
  user_id BIGINT NOT NULL, index_version VARCHAR(36) NOT NULL, chunk_index INT NOT NULL,
  page_number INT, section VARCHAR(240), content TEXT NOT NULL, token_estimate INT NOT NULL,
  UNIQUE(document_id,index_version,chunk_index),
  FOREIGN KEY(document_id) REFERENCES knowledge_document(id) ON DELETE CASCADE
);
CREATE INDEX kc_owner ON knowledge_chunk(user_id,knowledge_base_id,document_id);

CREATE TABLE knowledge_retrieval_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, knowledge_base_id VARCHAR(36) NOT NULL,
  strategy VARCHAR(20) NOT NULL, embedding_model_id VARCHAR(36), rerank_model_id VARCHAR(36),
  hit_count INT NOT NULL, latency_ms BIGINT NOT NULL, created_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(knowledge_base_id) REFERENCES knowledge_base(id) ON DELETE CASCADE
);
CREATE INDEX krl_owner ON knowledge_retrieval_log(user_id,created_at);
CREATE INDEX krl_base ON knowledge_retrieval_log(knowledge_base_id,created_at);

CREATE TABLE knowledge_vector_cleanup (
  index_version VARCHAR(36) PRIMARY KEY, collection_name VARCHAR(100) NOT NULL, user_id BIGINT NOT NULL,
  knowledge_base_id VARCHAR(36) NOT NULL, document_id VARCHAR(36) NOT NULL, retry_at TIMESTAMP(3) NOT NULL
);
CREATE INDEX kvc_retry ON knowledge_vector_cleanup(retry_at);

CREATE TABLE knowledge_turn (
  message_id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, selection_json TEXT NOT NULL,
  sources_json TEXT NOT NULL, latency_ms BIGINT NOT NULL, created_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(message_id) REFERENCES chat_messages(id) ON DELETE CASCADE
);
CREATE INDEX kt_owner ON knowledge_turn(user_id,created_at);

CREATE TABLE studyflow_notifications (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, title VARCHAR(200) NOT NULL, content TEXT NOT NULL,
  notification_type VARCHAR(40) NOT NULL DEFAULT 'scheduled_task',related_id VARCHAR(36),read_at TIMESTAMP(3),
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
ALTER TABLE studyflow_user_preferences ADD COLUMN notification_options TEXT;
ALTER TABLE studyflow_notifications ADD COLUMN event_key VARCHAR(180);
ALTER TABLE studyflow_notifications ADD COLUMN event_type VARCHAR(48);
ALTER TABLE studyflow_notifications ADD COLUMN severity VARCHAR(16) NOT NULL DEFAULT 'info';
ALTER TABLE studyflow_notifications ADD COLUMN visible BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE studyflow_notifications ADD COLUMN deleted_at TIMESTAMP(3) NULL;
CREATE UNIQUE INDEX notification_once ON studyflow_notifications(user_id,event_key);
CREATE INDEX notification_inbox ON studyflow_notifications(user_id,visible,deleted_at,created_at,id);
CREATE INDEX notification_unread ON studyflow_notifications(user_id,visible,deleted_at,read_at);
CREATE TABLE studyflow_notification_delivery (
  message_id VARCHAR(36) NOT NULL, channel VARCHAR(16) NOT NULL, state VARCHAR(20) NOT NULL,
  attempts INT NOT NULL DEFAULT 0, due_at TIMESTAMP(3) NOT NULL, sent_at TIMESTAMP(3) NULL,
  error_code VARCHAR(40), destination_version VARCHAR(36) NOT NULL,
  PRIMARY KEY(message_id,channel), FOREIGN KEY(message_id) REFERENCES studyflow_notifications(id) ON DELETE CASCADE
);
CREATE INDEX notification_due ON studyflow_notification_delivery(state,due_at);
CREATE TABLE user_memory (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, category VARCHAR(32) NOT NULL,
  content VARCHAR(1000) NOT NULL, normalized_key VARCHAR(160) NOT NULL, source_type VARCHAR(24) NOT NULL,
  source_conversation_id VARCHAR(36), source_message_id VARCHAR(36), importance SMALLINT NOT NULL DEFAULT 3,
  confidence DECIMAL(4,3) NOT NULL DEFAULT 1.000, status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE', generation BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  last_used_at TIMESTAMP(3), FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  UNIQUE(user_id,normalized_key), INDEX idx_user_memory_active(user_id,status,importance,updated_at)
);
CREATE TABLE user_memory_summary (
  user_id BIGINT PRIMARY KEY, summary TEXT NOT NULL, version BIGINT NOT NULL DEFAULT 1, generation BIGINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'READY', last_attempt BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_execution (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id VARCHAR(36) NOT NULL,
  message_id VARCHAR(36) NOT NULL UNIQUE, status VARCHAR(20) NOT NULL, rounds INT NOT NULL DEFAULT 0,
  started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), ended_at TIMESTAMP(3) NULL,
  INDEX idx_agent_history(user_id,conversation_id,started_at), FOREIGN KEY(conversation_id) REFERENCES chat_conversations(id) ON DELETE CASCADE
);
CREATE TABLE agent_tool_execution (
  task_id VARCHAR(36) NOT NULL, step_no INT NOT NULL, tool VARCHAR(64) NOT NULL, status VARCHAR(20) NOT NULL,
  summary VARCHAR(250), resource_id VARCHAR(80), result_json TEXT, started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), ended_at TIMESTAMP(3) NULL,
  PRIMARY KEY(task_id,step_no), FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
CREATE TABLE agent_confirmation (
  id VARCHAR(36) PRIMARY KEY, task_id VARCHAR(36) NOT NULL, step_no INT NOT NULL, status VARCHAR(20) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL, decided_at TIMESTAMP(3) NULL, UNIQUE(task_id,step_no),
  FOREIGN KEY(task_id,step_no) REFERENCES agent_tool_execution(task_id,step_no) ON DELETE CASCADE
);
CREATE TABLE agent_preferences (
  user_id BIGINT PRIMARY KEY, strategy VARCHAR(12) NOT NULL, model_id VARCHAR(36), allow_json BOOLEAN NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_probe (
  user_id BIGINT NOT NULL, model_id VARCHAR(36) NOT NULL, fingerprint CHAR(64) NOT NULL, status VARCHAR(32) NOT NULL,
  tested_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), PRIMARY KEY(user_id,model_id),
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_mail_grant (
  user_id BIGINT PRIMARY KEY, account_id VARCHAR(36) NOT NULL, sender VARCHAR(254) NOT NULL, recipient VARCHAR(254) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL, interval_minutes INT NOT NULL, next_at TIMESTAMP(3) NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_qq_dispatch (
  user_id BIGINT NOT NULL, source_id VARCHAR(36) NOT NULL, task_id VARCHAR(36) NOT NULL, PRIMARY KEY(user_id,source_id),
  FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
CREATE TABLE agent_mail_dispatch (
  user_id BIGINT NOT NULL, source_id VARCHAR(36) NOT NULL, task_id VARCHAR(36) NOT NULL, PRIMARY KEY(user_id,source_id),
  FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
CREATE TABLE studyflow_recordings (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL, course VARCHAR(120) NOT NULL,
  scene VARCHAR(32) NOT NULL, language VARCHAR(32) NOT NULL,
  duration_ms BIGINT NOT NULL, size_bytes BIGINT NOT NULL, mime_type VARCHAR(80) NOT NULL,
  audio_key VARCHAR(36), bookmarks_json MEDIUMTEXT,
  transcription_status VARCHAR(16) NOT NULL, transcript_text MEDIUMTEXT, transcript_language VARCHAR(32),
  summary_status VARCHAR(16) NOT NULL, summary_text MEDIUMTEXT, points_text MEDIUMTEXT, outline_text MEDIUMTEXT, note_id VARCHAR(36),
  task_id VARCHAR(36), task_type VARCHAR(24), task_started TIMESTAMP(3) NULL,
  asr_model VARCHAR(255), text_model VARCHAR(255), elapsed_ms BIGINT, last_error VARCHAR(300),
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  INDEX idx_recordings_user_created(user_id,created_at), INDEX idx_recordings_task(task_started),
  CONSTRAINT fk_recordings_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS ocr_files (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, filename VARCHAR(240) NOT NULL,
  mime_type VARCHAR(32) NOT NULL, size_bytes BIGINT NOT NULL, width_px INT NOT NULL, height_px INT NOT NULL,
  image_bytes LONGBLOB NOT NULL, retained BOOLEAN NOT NULL DEFAULT FALSE, created_at TIMESTAMP(3) NOT NULL,
  CONSTRAINT fk_ocr_files_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS ocr_tasks (
  split_ratio DOUBLE,
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, file_id VARCHAR(36),
  request_key VARCHAR(36) NOT NULL, retry_of VARCHAR(36), engine_id VARCHAR(36) NOT NULL,
  engine_name VARCHAR(255) NOT NULL, model_name VARCHAR(255) NOT NULL,
  provider_id VARCHAR(36) NOT NULL, provider_name VARCHAR(255) NOT NULL, revision VARCHAR(64) NOT NULL,
  prompt_profile VARCHAR(20) NOT NULL, mode_name VARCHAR(20) NOT NULL, language_code VARCHAR(12) NOT NULL,
  options_json VARCHAR(200) NOT NULL, range_name VARCHAR(8) NOT NULL, task_status VARCHAR(16) NOT NULL,
  attempts INT NOT NULL DEFAULT 0, error_code VARCHAR(64), error_message VARCHAR(300), usage_json VARCHAR(300),
  created_at TIMESTAMP(3) NOT NULL, due_at TIMESTAMP(3) NOT NULL, deadline_at TIMESTAMP(3) NOT NULL,
  completed_at TIMESTAMP(3), UNIQUE(user_id,request_key),
  CONSTRAINT fk_ocr_tasks_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ocr_tasks_file FOREIGN KEY(file_id) REFERENCES ocr_files(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS ocr_results (
  task_id VARCHAR(36) PRIMARY KEY, original_output MEDIUMTEXT NOT NULL, original_result MEDIUMTEXT NOT NULL,
  edited_result MEDIUMTEXT, version_no INT NOT NULL DEFAULT 1,
  CONSTRAINT fk_ocr_results_task FOREIGN KEY(task_id) REFERENCES ocr_tasks(id) ON DELETE CASCADE
);
