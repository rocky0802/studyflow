ALTER TABLE studyflow_bot_connections
  ADD COLUMN callback_key VARCHAR(64) NULL,
  ADD COLUMN auth_status VARCHAR(24) NOT NULL DEFAULT 'NOT_VERIFIED',
  ADD COLUMN callback_status VARCHAR(24) NOT NULL DEFAULT 'NOT_CONFIGURED',
  ADD COLUMN last_error_code VARCHAR(80) NULL,
  ADD COLUMN last_error_message VARCHAR(500) NULL,
  ADD COLUMN last_event_at TIMESTAMP(3) NULL,
  ADD UNIQUE KEY uk_studyflow_bot_callback_key(callback_key);

CREATE TABLE studyflow_bot_events (
  id VARCHAR(36) PRIMARY KEY,
  bot_id VARCHAR(36) NOT NULL,
  external_event_id VARCHAR(255) NOT NULL,
  event_type VARCHAR(80) NOT NULL,
  received_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_studyflow_bot_event(bot_id, external_event_id),
  INDEX idx_studyflow_bot_events_time(bot_id, received_at),
  FOREIGN KEY (bot_id) REFERENCES studyflow_bots(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
