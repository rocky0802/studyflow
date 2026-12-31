CREATE TABLE agent_preferences (
  user_id BIGINT PRIMARY KEY, strategy VARCHAR(12) NOT NULL, model_id VARCHAR(36), allow_json BOOLEAN NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_probe (
  user_id BIGINT NOT NULL, model_id VARCHAR(36) NOT NULL, fingerprint CHAR(64) NOT NULL, status VARCHAR(32) NOT NULL,
  tested_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), PRIMARY KEY(user_id,model_id),
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_mail_grant (
  user_id BIGINT PRIMARY KEY, account_id VARCHAR(36) NOT NULL, sender VARCHAR(254) NOT NULL, recipient VARCHAR(254) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL, interval_minutes INT NOT NULL, next_at TIMESTAMP(3) NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE TABLE agent_mail_dispatch (
  user_id BIGINT NOT NULL, source_id VARCHAR(36) NOT NULL, task_id VARCHAR(36) NOT NULL, PRIMARY KEY(user_id,source_id),
  FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
