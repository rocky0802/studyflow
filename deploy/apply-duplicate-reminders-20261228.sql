-- Separate manual operation, using the reviewed temporary table in the same connection.
-- Read deploy/duplicate-reminders-runbook.md before enabling. This script never commits.
SET @incident_approved = 0;
SET SESSION time_zone = '+08:00';
START TRANSACTION;

SELECT COUNT(*)=266 AND COUNT(DISTINCT id)=266
       AND COUNT(DISTINCT task_id,scheduled_at)=2
       AND SUM(group_size=133 AND position_in_group>1)=264
       AND SUM(group_size=133 AND position_in_group=1)=2
INTO @incident_shape_ok FROM reminder_review;

-- Revalidate both complete groups, including the two rows being kept.
SELECT COUNT(*)=266 AND COUNT(DISTINCT n.id)=266
INTO @incident_current_ok
FROM reminder_review r
JOIN studyflow_notifications n ON n.id=r.id AND n.user_id=r.user_id AND n.event_key=r.event_key
JOIN studyflow_task_execution_logs l ON l.execution_id=r.execution_id AND l.notification_id=n.id
  AND l.user_id=n.user_id AND l.task_id=n.related_id AND l.task_id=r.task_id
  AND l.scheduled_at=r.scheduled_at AND l.started_at=r.started_at
WHERE l.user_id=1 AND l.trigger_type='scheduled' AND l.retry_count=0 AND l.execution_status='SUCCESS'
  AND l.logical_id IS NULL
  AND l.started_at BETWEEN FROM_UNIXTIME(1798390780.127) AND FROM_UNIXTIME(1798392765.471)
  AND ((l.task_id='22c832bb-671d-42b0-bdfb-c1fc5a47d78b' AND l.scheduled_at='2026-12-28 04:01:00.000')
    OR (l.task_id='b422e180-7879-4d7f-840f-c5f3e5c58c9c' AND l.scheduled_at='2026-12-28 06:00:00.000'))
  AND n.event_type='REMINDER' AND n.event_key=CONCAT('REMINDER:',l.execution_id)
  AND n.visible=TRUE AND n.deleted_at IS NULL AND n.read_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM studyflow_notification_delivery d WHERE d.message_id=n.id);

SET @incident_batch_time = CURRENT_TIMESTAMP(3);
UPDATE studyflow_notifications n
JOIN reminder_review r ON r.id=n.id AND r.user_id=n.user_id AND r.event_key=n.event_key
SET n.deleted_at=@incident_batch_time
WHERE @incident_approved=1 AND @incident_shape_ok=1 AND @incident_current_ok=1
  AND r.group_size=133 AND r.position_in_group>1
  AND n.visible=TRUE AND n.deleted_at IS NULL AND n.read_at IS NULL;
SELECT ROW_COUNT() AS soft_deleted_expected_264, @incident_batch_time AS batch_time,
       @incident_shape_ok AS shape_ok, @incident_current_ok AS current_ok;
SELECT n.id,n.event_key,n.deleted_at AS batch_time
FROM studyflow_notifications n JOIN reminder_review r ON r.id=n.id AND r.user_id=n.user_id AND r.event_key=n.event_key
WHERE @incident_approved=1 AND r.position_in_group>1 AND n.deleted_at=@incident_batch_time
ORDER BY r.task_id,r.position_in_group;
-- Leave autocommit/connection unchanged. Explicitly COMMIT or ROLLBACK following the runbook.
