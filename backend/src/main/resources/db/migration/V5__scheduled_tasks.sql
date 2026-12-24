CREATE TABLE IF NOT EXISTS studyflow_scheduled_tasks (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  name VARCHAR(160) NOT NULL,
  description VARCHAR(1000) NULL,
  task_type VARCHAR(32) NOT NULL,
  schedule_type VARCHAR(16) NOT NULL,
  cron_expression VARCHAR(120) NULL,
  schedule_config TEXT NULL,
  timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Shanghai',
  execution_config TEXT NULL,
  model_id VARCHAR(36) NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  schedule_status VARCHAR(20) NOT NULL DEFAULT 'ENABLED',
  next_run_at TIMESTAMP(3) NULL,
  last_run_at TIMESTAMP(3) NULL,
  last_run_status VARCHAR(20) NULL,
  timeout_seconds INT NOT NULL DEFAULT 120,
  max_retries INT NOT NULL DEFAULT 0,
  retry_interval_seconds INT NOT NULL DEFAULT 600,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_scheduled_tasks_user_enabled(user_id, enabled),
  INDEX idx_scheduled_tasks_next_run(enabled, next_run_at),
  CONSTRAINT fk_scheduled_tasks_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  CONSTRAINT fk_scheduled_tasks_model FOREIGN KEY(model_id) REFERENCES ai_models(id) ON DELETE SET NULL
);

CREATE TABLE IF NOT EXISTS studyflow_task_execution_logs (
  id VARCHAR(36) PRIMARY KEY,
  task_id VARCHAR(36) NOT NULL,
  user_id BIGINT NOT NULL,
  task_name_snapshot VARCHAR(160) NOT NULL,
  execution_id VARCHAR(36) NOT NULL,
  scheduled_at TIMESTAMP(3) NULL,
  started_at TIMESTAMP(3) NOT NULL,
  finished_at TIMESTAMP(3) NULL,
  duration_ms BIGINT NULL,
  trigger_type VARCHAR(16) NOT NULL,
  execution_status VARCHAR(20) NOT NULL,
  retry_count INT NOT NULL DEFAULT 0,
  result_summary VARCHAR(1000) NULL,
  result_reference VARCHAR(500) NULL,
  error_code VARCHAR(80) NULL,
  error_message VARCHAR(1000) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_task_execution_id(execution_id),
  INDEX idx_task_execution_user_time(user_id, started_at),
  INDEX idx_task_execution_task_time(task_id, started_at),
  CONSTRAINT fk_task_execution_task FOREIGN KEY(task_id) REFERENCES studyflow_scheduled_tasks(id) ON DELETE CASCADE,
  CONSTRAINT fk_task_execution_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_task_templates (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NULL,
  name VARCHAR(160) NOT NULL,
  description VARCHAR(1000) NULL,
  category VARCHAR(80) NULL,
  task_type VARCHAR(32) NOT NULL,
  default_schedule_config TEXT NULL,
  default_execution_config TEXT NULL,
  is_system BOOLEAN NOT NULL DEFAULT FALSE,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_task_templates_scope(user_id, enabled),
  CONSTRAINT fk_task_template_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_notifications (
  id VARCHAR(36) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL,
  content TEXT NOT NULL,
  notification_type VARCHAR(40) NOT NULL DEFAULT 'scheduled_task',
  related_id VARCHAR(36) NULL,
  read_at TIMESTAMP(3) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  INDEX idx_notifications_user_time(user_id, created_at),
  CONSTRAINT fk_notifications_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

INSERT INTO studyflow_task_templates(id,name,description,category,task_type,default_schedule_config,default_execution_config,is_system)
VALUES
 ('daily-plan','每日学习计划','每天生成一份可执行的学习安排','学习','ai','{"scheduleType":"daily","runTime":"08:00"}','{"prompt":"请根据我的学习目标生成今天的学习计划。","notificationChannels":["in_app"]}',TRUE),
 ('paper-reminder','论文阅读提醒','提醒完成当天的论文阅读','科研','reminder','{"scheduleType":"daily","runTime":"21:00"}','{"content":"请完成今天的论文阅读。","notificationChannels":["in_app"]}',TRUE),
 ('english-review','英语单词复习','按时生成英语单词复习内容','学习','review','{"scheduleType":"daily","runTime":"20:00"}','{"prompt":"生成今天的英语单词复习题。","notificationChannels":["in_app"]}',TRUE),
 ('weekly-summary','每周学习总结','汇总真实学习记录并给出建议','总结','ai','{"scheduleType":"weekly","weekdays":[7],"runTime":"20:00"}','{"prompt":"请总结本周学习进展并给出下周建议。","notificationChannels":["in_app"]}',TRUE),
 ('qq-reminder','QQ 学习提醒','通过已配置的 QQ Bot 发送学习提醒','通知','qqbot','{"scheduleType":"once","runTime":"09:00"}','{"content":"这是来自 StudyFlow 的定时提醒。","notificationChannels":["qqbot"]}',TRUE)
ON DUPLICATE KEY UPDATE name=VALUES(name),description=VALUES(description),default_schedule_config=VALUES(default_schedule_config),default_execution_config=VALUES(default_execution_config),enabled=VALUES(enabled);
