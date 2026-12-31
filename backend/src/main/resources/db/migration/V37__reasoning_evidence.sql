ALTER TABLE chat_messages ADD COLUMN request_model_id VARCHAR(255);
ALTER TABLE chat_messages ADD COLUMN request_protocol VARCHAR(64);
ALTER TABLE chat_messages ADD COLUMN reasoning_parameters TEXT;
ALTER TABLE chat_messages ADD COLUMN first_text_ms BIGINT;
ALTER TABLE chat_messages ADD COLUMN elapsed_ms BIGINT;
ALTER TABLE ai_models ADD COLUMN reasoning_probe TEXT;
ALTER TABLE ai_models ADD COLUMN probe_revision BIGINT NOT NULL DEFAULT 0;
