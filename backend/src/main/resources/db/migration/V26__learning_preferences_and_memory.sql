ALTER TABLE studyflow_user_preferences
  ADD COLUMN daily_study_goal_minutes SMALLINT NOT NULL DEFAULT 60,
  ADD COLUMN teaching_style VARCHAR(24) NOT NULL DEFAULT 'step-by-step',
  ADD COLUMN summary_detail_level VARCHAR(16) NOT NULL DEFAULT 'balanced',
  ADD COLUMN knowledge_output_format VARCHAR(24) NOT NULL DEFAULT 'outline',
  ADD COLUMN review_reminder_time VARCHAR(5) NOT NULL DEFAULT '20:00',
  ADD COLUMN auto_generate_knowledge_points BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN auto_generate_review_suggestions BOOLEAN NOT NULL DEFAULT TRUE,
  ADD COLUMN learning_memory_enabled BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE user_memory (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  category VARCHAR(32) NOT NULL,
  content VARCHAR(1000) NOT NULL,
  normalized_key VARCHAR(160) NOT NULL,
  source_type VARCHAR(24) NOT NULL,
  source_conversation_id VARCHAR(36) NULL,
  source_message_id VARCHAR(36) NULL,
  importance SMALLINT NOT NULL DEFAULT 3,
  confidence DECIMAL(4,3) NOT NULL DEFAULT 1.000,
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  generation BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  last_used_at TIMESTAMP(3) NULL,
  CONSTRAINT fk_user_memory_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT uk_user_memory_key UNIQUE(user_id, normalized_key),
  INDEX idx_user_memory_active(user_id, status, importance)
);

CREATE TABLE user_memory_summary (
  user_id BIGINT PRIMARY KEY,
  summary TEXT NOT NULL,
  version BIGINT NOT NULL DEFAULT 1,
  generation BIGINT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'READY',
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_user_memory_summary_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
