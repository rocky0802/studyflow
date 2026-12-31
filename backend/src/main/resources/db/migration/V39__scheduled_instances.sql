CREATE TABLE studyflow_task_instances (
  task_id VARCHAR(36) NOT NULL,
  scheduled_at TIMESTAMP(3) NOT NULL,
  logical_id VARCHAR(36) NOT NULL,
  PRIMARY KEY (task_id,scheduled_at)
);
INSERT INTO studyflow_task_instances(task_id,scheduled_at,logical_id)
SELECT task_id,scheduled_at,MIN(execution_id) FROM studyflow_task_execution_logs
WHERE scheduled_at IS NOT NULL AND trigger_type IN ('scheduled','retry') GROUP BY task_id,scheduled_at;
ALTER TABLE studyflow_task_execution_logs ADD COLUMN logical_id VARCHAR(36) NULL;
CREATE UNIQUE INDEX uk_task_attempt ON studyflow_task_execution_logs(logical_id,retry_count);
CREATE INDEX idx_task_notification ON studyflow_task_execution_logs(notification_id,user_id);
