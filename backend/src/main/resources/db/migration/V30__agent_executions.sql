CREATE TABLE agent_execution (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id VARCHAR(36) NOT NULL,
  message_id VARCHAR(36) NOT NULL UNIQUE, status VARCHAR(20) NOT NULL, rounds INT NOT NULL DEFAULT 0,
  started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), ended_at TIMESTAMP(3) NULL,
  INDEX idx_agent_history(user_id,conversation_id,started_at), FOREIGN KEY(conversation_id) REFERENCES chat_conversations(id) ON DELETE CASCADE
);
CREATE TABLE agent_tool_execution (
  task_id VARCHAR(36) NOT NULL, step_no INT NOT NULL, tool VARCHAR(64) NOT NULL, status VARCHAR(20) NOT NULL,
  summary VARCHAR(250), resource_id VARCHAR(80), started_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3), ended_at TIMESTAMP(3) NULL,
  PRIMARY KEY(task_id,step_no), FOREIGN KEY(task_id) REFERENCES agent_execution(id) ON DELETE CASCADE
);
CREATE TABLE agent_confirmation (
  id VARCHAR(36) PRIMARY KEY, task_id VARCHAR(36) NOT NULL, step_no INT NOT NULL, status VARCHAR(20) NOT NULL,
  expires_at TIMESTAMP(3) NOT NULL, decided_at TIMESTAMP(3) NULL, UNIQUE(task_id,step_no),
  FOREIGN KEY(task_id,step_no) REFERENCES agent_tool_execution(task_id,step_no) ON DELETE CASCADE
);
