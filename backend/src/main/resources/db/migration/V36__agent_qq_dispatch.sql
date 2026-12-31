CREATE TABLE agent_qq_dispatch (
  user_id BIGINT NOT NULL, source_id VARCHAR(36) NOT NULL, task_id VARCHAR(36) NOT NULL, PRIMARY KEY(user_id,source_id),
  FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
