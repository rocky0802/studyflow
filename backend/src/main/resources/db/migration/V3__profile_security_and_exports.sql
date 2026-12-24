CREATE TABLE studyflow_user_security_events (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  event_type VARCHAR(32) NOT NULL,
  device_name VARCHAR(160) NULL,
  masked_ip VARCHAR(64) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_profile_security_user_time(user_id, event_type, created_at),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE TABLE studyflow_user_security_limits (
  user_id BIGINT NOT NULL,
  action VARCHAR(32) NOT NULL,
  window_until TIMESTAMP(3) NOT NULL,
  attempts INT NOT NULL,
  PRIMARY KEY (user_id, action),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE studyflow_user_email_challenges (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  session_id VARCHAR(36) NOT NULL,
  purpose VARCHAR(16) NOT NULL,
  email VARCHAR(255) NOT NULL,
  code_hash VARCHAR(100) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  UNIQUE (user_id, purpose),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE studyflow_user_exports (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  format VARCHAR(12) NOT NULL,
  payload MEDIUMBLOB NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  INDEX idx_user_exports_expiry(expires_at),
  INDEX idx_user_exports_owner(user_id, expires_at),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE studyflow_user_deletion_requests (
  user_id BIGINT PRIMARY KEY,
  id VARCHAR(36) NOT NULL UNIQUE,
  session_id VARCHAR(36) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL,
  confirmed_at TIMESTAMP(3) NULL,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
