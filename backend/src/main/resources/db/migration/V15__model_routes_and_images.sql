ALTER TABLE ai_providers ADD COLUMN default_headers JSON NULL;
ALTER TABLE ai_models
  ADD COLUMN default_protocol VARCHAR(48) NULL,
  ADD COLUMN routing JSON NULL,
  ADD COLUMN test_status VARCHAR(24) NULL,
  ADD COLUMN last_test_at TIMESTAMP(3) NULL,
  ADD COLUMN last_test_error VARCHAR(500) NULL;

-- Snapshot the legacy provider protocol. Future provider edits must not reroute existing models.
UPDATE ai_models m JOIN ai_providers p ON p.id=m.provider_id
SET m.default_protocol=p.endpoint_type, m.updated_at=m.updated_at WHERE m.model_type='CHAT';

ALTER TABLE chat_messages ADD COLUMN message_type VARCHAR(12) NOT NULL DEFAULT 'TEXT',
  ADD COLUMN image_task_id VARCHAR(36) NULL;

CREATE TABLE ai_image_tasks (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id VARCHAR(36),
  model_config_id VARCHAR(36), model_name VARCHAR(200) NOT NULL, protocol VARCHAR(48) NOT NULL,
  endpoint VARCHAR(768) NOT NULL, prompt TEXT NOT NULL, parameters_json TEXT NOT NULL,
  status VARCHAR(16) NOT NULL, error_code VARCHAR(80), error_message VARCHAR(500),
  result_json TEXT, latency_ms BIGINT, test_request BOOLEAN NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), expires_at TIMESTAMP(3) NOT NULL,
  INDEX idx_image_owner(user_id,conversation_id,created_at), INDEX idx_image_pending(status,expires_at),
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(conversation_id) REFERENCES chat_conversations(id) ON DELETE CASCADE,
  FOREIGN KEY(model_config_id) REFERENCES ai_models(id) ON DELETE SET NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
