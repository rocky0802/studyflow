CREATE TABLE agent_authorization (
  task_id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  scope VARCHAR(300) NOT NULL,
  timezone VARCHAR(64) NOT NULL,
  run_time VARCHAR(5) NOT NULL,
  max_runs INT NOT NULL,
  account_id BIGINT NULL,
  recipient VARCHAR(254) NULL,
  granted_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  valid_until TIMESTAMP(3) NOT NULL,
  last_occurrence TIMESTAMP(3) NULL,
  revoked_at TIMESTAMP(3) NULL,
  FOREIGN KEY(task_id) REFERENCES studyflow_scheduled_tasks(id) ON DELETE CASCADE,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
