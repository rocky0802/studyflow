CREATE TABLE learning_todo (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL,
  description VARCHAR(1000) NOT NULL,
  priority VARCHAR(12) NOT NULL,
  status VARCHAR(12) NOT NULL,
  scheduled_at BIGINT NOT NULL,
  due_at BIGINT,
  completed_at BIGINT,
  source_type VARCHAR(24),
  source_id VARCHAR(64),
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  deleted BOOLEAN NOT NULL DEFAULT FALSE,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX learning_todo_schedule ON learning_todo(user_id, deleted, scheduled_at);
CREATE INDEX learning_todo_completion ON learning_todo(user_id, deleted, completed_at);
CREATE INDEX learning_todo_due ON learning_todo(user_id, deleted, status, due_at);

CREATE TABLE learning_session (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  started_at BIGINT NOT NULL,
  last_heartbeat_at BIGINT NOT NULL,
  heartbeat_sequence BIGINT NOT NULL,
  ended_at BIGINT,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX learning_session_owner ON learning_session(user_id, ended_at);
CREATE INDEX learning_session_expiry ON learning_session(ended_at, last_heartbeat_at);

CREATE TABLE learning_interval (
  user_id BIGINT NOT NULL,
  started_at BIGINT NOT NULL,
  ended_at BIGINT NOT NULL,
  PRIMARY KEY (user_id, started_at),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE learning_daily_suggestion (
  user_id BIGINT NOT NULL,
  suggestion_date DATE NOT NULL,
  timezone VARCHAR(64) NOT NULL,
  payload TEXT,
  attempted_at BIGINT NOT NULL,
  PRIMARY KEY (user_id, suggestion_date),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE learning_document_activity (
  document_id VARCHAR(36) NOT NULL,
  version_id VARCHAR(36) NOT NULL,
  user_id BIGINT NOT NULL,
  activity_type VARCHAR(24) NOT NULL,
  occurred_at BIGINT NOT NULL,
  PRIMARY KEY (document_id, version_id, activity_type),
  FOREIGN KEY (document_id) REFERENCES knowledge_document(id) ON DELETE CASCADE
);
CREATE INDEX learning_doc_activity_owner ON learning_document_activity(user_id, occurred_at);
