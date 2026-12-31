CREATE TABLE ocr_files (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  filename VARCHAR(240) NOT NULL,
  mime_type VARCHAR(32) NOT NULL,
  size_bytes BIGINT NOT NULL,
  width_px INT NOT NULL,
  height_px INT NOT NULL,
  image_bytes LONGBLOB NOT NULL,
  retained BOOLEAN NOT NULL DEFAULT FALSE,
  created_at TIMESTAMP(3) NOT NULL,
  INDEX idx_ocr_files_user(user_id,created_at),
  CONSTRAINT fk_ocr_files_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE ocr_tasks (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  file_id VARCHAR(36),
  request_key VARCHAR(36) NOT NULL,
  retry_of VARCHAR(36),
  engine_id VARCHAR(36) NOT NULL,
  engine_name VARCHAR(255) NOT NULL,
  model_name VARCHAR(255) NOT NULL,
  provider_id VARCHAR(36) NOT NULL,
  provider_name VARCHAR(255) NOT NULL,
  revision VARCHAR(64) NOT NULL,
  prompt_profile VARCHAR(20) NOT NULL,
  mode_name VARCHAR(20) NOT NULL,
  language_code VARCHAR(12) NOT NULL,
  options_json VARCHAR(200) NOT NULL,
  range_name VARCHAR(8) NOT NULL,
  task_status VARCHAR(16) NOT NULL,
  attempts INT NOT NULL DEFAULT 0,
  error_code VARCHAR(64),
  error_message VARCHAR(300),
  usage_json VARCHAR(300),
  created_at TIMESTAMP(3) NOT NULL,
  due_at TIMESTAMP(3) NOT NULL,
  deadline_at TIMESTAMP(3) NOT NULL,
  completed_at TIMESTAMP(3) NULL,
  UNIQUE (user_id,request_key),
  INDEX idx_ocr_tasks_history(user_id,file_id,created_at),
  INDEX idx_ocr_tasks_probes(user_id,engine_id,revision,mode_name,language_code,created_at),
  INDEX idx_ocr_tasks_queue(task_status,due_at),
  INDEX idx_ocr_tasks_deadline(task_status,deadline_at),
  CONSTRAINT fk_ocr_tasks_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_ocr_tasks_file FOREIGN KEY(file_id) REFERENCES ocr_files(id) ON DELETE CASCADE
);

CREATE TABLE ocr_results (
  task_id VARCHAR(36) PRIMARY KEY,
  original_output MEDIUMTEXT NOT NULL,
  original_result MEDIUMTEXT NOT NULL,
  edited_result MEDIUMTEXT,
  version_no INT NOT NULL DEFAULT 1,
  CONSTRAINT fk_ocr_results_task FOREIGN KEY(task_id) REFERENCES ocr_tasks(id) ON DELETE CASCADE
);
