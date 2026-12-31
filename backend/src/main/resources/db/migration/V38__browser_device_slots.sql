ALTER TABLE studyflow_user_sessions ADD COLUMN device_id VARCHAR(36) NULL;
CREATE UNIQUE INDEX uk_session_device ON studyflow_user_sessions(user_id,device_id);
