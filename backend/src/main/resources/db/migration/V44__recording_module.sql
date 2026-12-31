CREATE TABLE studyflow_recordings (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL, course VARCHAR(120) NOT NULL,
  scene VARCHAR(32) NOT NULL, language VARCHAR(32) NOT NULL,
  duration_ms BIGINT NOT NULL, size_bytes BIGINT NOT NULL, mime_type VARCHAR(80) NOT NULL,
  audio_key VARCHAR(36), bookmarks_json MEDIUMTEXT,
  transcription_status VARCHAR(16) NOT NULL, transcript_text MEDIUMTEXT, transcript_language VARCHAR(32),
  summary_status VARCHAR(16) NOT NULL, summary_text MEDIUMTEXT, points_text MEDIUMTEXT, note_id VARCHAR(36),
  task_id VARCHAR(36), task_type VARCHAR(24), task_started TIMESTAMP(3) NULL,
  asr_model VARCHAR(255), text_model VARCHAR(255), elapsed_ms BIGINT, last_error VARCHAR(300),
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  INDEX idx_recordings_user_created(user_id,created_at), INDEX idx_recordings_task(task_started),
  CONSTRAINT fk_recordings_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
