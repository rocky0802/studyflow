ALTER TABLE studyflow_bots
  ADD COLUMN reply_language VARCHAR(32) NOT NULL DEFAULT '中文',
  ADD COLUMN max_reply_length INT NOT NULL DEFAULT 1200;

ALTER TABLE studyflow_bot_connections
  ADD COLUMN environment VARCHAR(16) NOT NULL DEFAULT 'production';

CREATE INDEX idx_studyflow_bot_events_received ON studyflow_bot_events(bot_id, received_at);
