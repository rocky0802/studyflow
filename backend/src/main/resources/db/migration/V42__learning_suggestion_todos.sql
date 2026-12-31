CREATE TABLE learning_suggestion_todo (
  user_id BIGINT NOT NULL,
  suggestion_date DATE NOT NULL,
  generated_at VARCHAR(40) NOT NULL,
  action_index SMALLINT NOT NULL,
  todo_id VARCHAR(36) NOT NULL,
  PRIMARY KEY (user_id, suggestion_date, generated_at, action_index),
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
