INSERT INTO studyflow_task_instances(task_id,scheduled_at,logical_id)
SELECT l.task_id,l.scheduled_at,MIN(l.execution_id)
FROM studyflow_task_execution_logs l
LEFT JOIN studyflow_task_instances s ON s.task_id=l.task_id AND s.scheduled_at=l.scheduled_at
WHERE l.scheduled_at IS NOT NULL AND l.trigger_type='catch_up' AND s.task_id IS NULL
GROUP BY l.task_id,l.scheduled_at;
