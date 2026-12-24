-- Keep the existing primary key and its foreign keys intact. New accounts supply
-- their own IDs, which also works when a legacy table retains AUTO_INCREMENT.
-- Backfill legacy names before enforcing NOT NULL (MySQL DDL auto-commits).
UPDATE studyflow_users SET username=CONCAT('学流用户', id) WHERE username IS NULL OR TRIM(username)='';
ALTER TABLE studyflow_users MODIFY username VARCHAR(80) NOT NULL;
ALTER TABLE studyflow_users ADD COLUMN avatar_url VARCHAR(1024) NULL;
ALTER TABLE studyflow_users ADD COLUMN bio VARCHAR(200) NULL;
ALTER TABLE studyflow_users ADD COLUMN email_verified TINYINT(1) NOT NULL DEFAULT 0;
ALTER TABLE studyflow_users ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER';
ALTER TABLE studyflow_users ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE studyflow_users ADD COLUMN updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3);
ALTER TABLE studyflow_users ADD COLUMN last_login_at TIMESTAMP(3) NULL;
ALTER TABLE studyflow_users ADD COLUMN deleted_at TIMESTAMP(3) NULL;

CREATE TABLE studyflow_user_id_registry (
  user_id BIGINT PRIMARY KEY,
  allocated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_user_id_registry_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE RESTRICT
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
INSERT INTO studyflow_user_id_registry(user_id) SELECT id FROM studyflow_users;

CREATE TABLE studyflow_user_sessions (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  token_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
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
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

INSERT IGNORE INTO studyflow_user_sessions(id,user_id,token_hash,device_name,user_agent,ip_address,created_at,last_active_at,expires_at)
SELECT UUID(),u.id,SHA2(t.token,256),'升级前登录设备',NULL,NULL,t.created_at,t.created_at,t.expires_at
FROM studyflow_tokens t JOIN studyflow_users u ON u.email=t.email
WHERE t.expires_at>CURRENT_TIMESTAMP AND u.status='ACTIVE';

CREATE TABLE studyflow_user_learning_profiles (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  school VARCHAR(200) NULL,
  education_level VARCHAR(40) NULL,
  major VARCHAR(200) NULL,
  grade VARCHAR(80) NULL,
  learning_directions JSON NOT NULL,
  learning_goals JSON NOT NULL,
  goal_description VARCHAR(1000) NULL,
  daily_target_minutes SMALLINT UNSIGNED NULL,
  knowledge_level VARCHAR(40) NULL,
  learning_styles JSON NOT NULL,
  preferred_study_periods JSON NOT NULL,
  personalization_enabled TINYINT(1) NOT NULL DEFAULT 0,
  answer_detail VARCHAR(20) NOT NULL DEFAULT 'balanced',
  practical_examples TINYINT(1) NOT NULL DEFAULT 0,
  code_examples TINYINT(1) NOT NULL DEFAULT 0,
  review_questions TINYINT(1) NOT NULL DEFAULT 0,
  adaptive_difficulty TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_learning_profile(user_id),
  CONSTRAINT fk_user_learning_profile_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_user_preferences (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  theme VARCHAR(16) NOT NULL DEFAULT 'system',
  language VARCHAR(16) NOT NULL DEFAULT 'zh-CN',
  timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai',
  font_size SMALLINT UNSIGNED NOT NULL DEFAULT 14,
  default_model_id VARCHAR(36) NULL,
  notification_enabled TINYINT(1) NOT NULL DEFAULT 1,
  email_notification TINYINT(1) NOT NULL DEFAULT 1,
  qq_notification TINYINT(1) NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_preferences_user(user_id),
  INDEX idx_user_preferences_model(default_model_id),
  CONSTRAINT fk_user_preferences_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
ALTER TABLE studyflow_user_preferences ADD CONSTRAINT fk_user_preferences_model FOREIGN KEY(default_model_id) REFERENCES ai_models(id) ON DELETE SET NULL;

CREATE TABLE studyflow_user_bindings (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  platform VARCHAR(16) NOT NULL,
  app_id VARCHAR(128) NOT NULL DEFAULT '',
  external_user_id VARCHAR(255) NOT NULL,
  nickname VARCHAR(100) NULL,
  bound_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_user_binding_external(platform,app_id,external_user_id),
  UNIQUE KEY uk_user_binding_user_platform(user_id,platform),
  CONSTRAINT chk_user_binding_platform CHECK(platform IN ('qq','wechat')),
  CONSTRAINT fk_user_bindings_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
