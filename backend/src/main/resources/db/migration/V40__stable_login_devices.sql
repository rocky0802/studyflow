CREATE TABLE studyflow_login_devices (
  id VARCHAR(36) NOT NULL PRIMARY KEY,
  user_id BIGINT NOT NULL,
  device_id VARCHAR(36) NOT NULL,
  CONSTRAINT uk_login_device_owner UNIQUE (user_id,device_id),
  CONSTRAINT fk_login_device_owner FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

-- Only an existing browser identifier is evidence of device ownership.
INSERT INTO studyflow_login_devices(id,user_id,device_id)
SELECT id,user_id,device_id FROM studyflow_user_sessions WHERE device_id IS NOT NULL;

ALTER TABLE studyflow_user_sessions ADD INDEX idx_session_device(user_id,device_id);
ALTER TABLE studyflow_user_sessions DROP INDEX uk_session_device;
ALTER TABLE studyflow_user_sessions ADD CONSTRAINT fk_session_device
  FOREIGN KEY (user_id,device_id) REFERENCES studyflow_login_devices(user_id,device_id) ON DELETE CASCADE;
