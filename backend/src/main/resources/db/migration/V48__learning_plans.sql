CREATE TABLE learning_plan (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL,
  description VARCHAR(1000) NOT NULL,
  objective VARCHAR(1000) NOT NULL,
  start_date DATE NOT NULL,
  end_date DATE NOT NULL,
  daily_minutes INT NOT NULL,
  origin VARCHAR(12) NOT NULL,
  status VARCHAR(12) NOT NULL,
  model_id VARCHAR(64),
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX learning_plan_owner ON learning_plan(user_id,status,updated_at);

ALTER TABLE learning_todo ADD COLUMN plan_id VARCHAR(36);
ALTER TABLE learning_todo ADD COLUMN origin VARCHAR(12) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE learning_todo ADD COLUMN course_name VARCHAR(120) NOT NULL DEFAULT '';
ALTER TABLE learning_todo ADD COLUMN objective VARCHAR(1000) NOT NULL DEFAULT '';
ALTER TABLE learning_todo ADD COLUMN estimated_minutes INT NOT NULL DEFAULT 30;
ALTER TABLE learning_todo ADD COLUMN started_at BIGINT;
ALTER TABLE learning_todo ADD COLUMN actual_minutes INT;
ALTER TABLE learning_todo ADD COLUMN feedback TEXT;
ALTER TABLE learning_todo ADD COLUMN remind_at BIGINT;
ALTER TABLE learning_todo ADD COLUMN next_notice BIGINT;
ALTER TABLE learning_todo ADD CONSTRAINT todo_plan_fk FOREIGN KEY (plan_id) REFERENCES learning_plan(id) ON DELETE SET NULL;
CREATE INDEX learning_todo_plan ON learning_todo(user_id,plan_id,deleted,scheduled_at);
CREATE INDEX learning_todo_status ON learning_todo(user_id,deleted,status,scheduled_at);
CREATE INDEX learning_todo_notice ON learning_todo(next_notice,deleted,status);
ALTER TABLE learning_interval ADD COLUMN todo_id VARCHAR(36);
CREATE INDEX learning_interval_task ON learning_interval(user_id,todo_id);

CREATE TABLE learning_todo_resource (
  todo_id VARCHAR(36) NOT NULL,
  kind VARCHAR(12) NOT NULL,
  resource_id VARCHAR(64) NOT NULL,
  PRIMARY KEY (todo_id,kind,resource_id),
  FOREIGN KEY (todo_id) REFERENCES learning_todo(id) ON DELETE CASCADE
);

CREATE TABLE learning_generation (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  model_id VARCHAR(64),
  origin VARCHAR(12) NOT NULL,
  status VARCHAR(16) NOT NULL,
  adjust_plan_id VARCHAR(36),
  draft MEDIUMTEXT,
  plan_id VARCHAR(36),
  created_at BIGINT NOT NULL,
  updated_at BIGINT NOT NULL,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX learning_generation_owner ON learning_generation(user_id,created_at,status);

CREATE TABLE learning_routine (
  user_id BIGINT PRIMARY KEY,
  config TEXT NOT NULL,
  next_plan BIGINT,
  next_digest BIGINT,
  FOREIGN KEY (user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
CREATE INDEX learning_plan_due ON learning_routine(next_plan);
CREATE INDEX learning_digest_due ON learning_routine(next_digest);
