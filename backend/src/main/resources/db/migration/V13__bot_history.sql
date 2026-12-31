ALTER TABLE studyflow_bot_messages
  ADD COLUMN sender_name VARCHAR(128) NULL,
  ADD COLUMN event_at TIMESTAMP(3) NULL,
  ADD COLUMN reply_to_id VARCHAR(36) NULL,
  ADD INDEX idx_bot_message_reply(bot_id, reply_to_id),
  ADD INDEX idx_bot_message_pending(message_status, created_at);

-- Keep receipt keys independent of deletable message history, including legacy receipts.
INSERT IGNORE INTO studyflow_bot_events(id, bot_id, external_event_id, event_type)
SELECT UUID(), bot_id, CONCAT('msg:', SHA2(external_message_id, 256)), 'MESSAGE_RECEIPT'
FROM studyflow_bot_messages
WHERE direction='incoming' AND external_message_id IS NOT NULL AND external_message_id<>'';
