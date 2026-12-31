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
  PRIMARY KEY(message_id,channel),
  FOREIGN KEY(message_id) REFERENCES studyflow_notifications(id) ON DELETE CASCADE
);
CREATE INDEX notification_due ON studyflow_notification_delivery(state,due_at);
ALTER TABLE studyflow_mail_accounts ADD COLUMN inbox_validity BIGINT;
ALTER TABLE studyflow_mail_accounts ADD COLUMN inbox_watermark BIGINT;
