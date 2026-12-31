ALTER TABLE studyflow_bot_connections
  ADD COLUMN signature_public_key VARCHAR(256) NULL;

UPDATE studyflow_bot_connections
SET callback_key = REPLACE(UUID(), '-', '')
WHERE callback_key IS NULL;

