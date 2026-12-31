ALTER TABLE studyflow_scheduled_tasks ADD COLUMN run_count INT NOT NULL DEFAULT 0;
ALTER TABLE studyflow_scheduled_tasks ADD COLUMN retry_attempt INT NOT NULL DEFAULT 0;
ALTER TABLE studyflow_scheduled_tasks ADD COLUMN scheduled_for TIMESTAMP(3) NULL;
ALTER TABLE studyflow_scheduled_tasks ADD COLUMN claim_id VARCHAR(36) NULL;
ALTER TABLE studyflow_scheduled_tasks ADD COLUMN claimed_at TIMESTAMP(3) NULL;
UPDATE studyflow_scheduled_tasks SET run_count=(SELECT COUNT(*) FROM studyflow_task_execution_logs l
  WHERE l.task_id=studyflow_scheduled_tasks.id AND l.trigger_type='scheduled');
UPDATE studyflow_scheduled_tasks SET enabled=FALSE,
  schedule_status=CASE WHEN last_run_status IN ('FAILED','TIMEOUT') THEN 'FAILED' ELSE 'COMPLETED' END
  WHERE schedule_status='COMPLETED' AND next_run_at IS NULL;
