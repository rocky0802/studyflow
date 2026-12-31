-- MySQL 8. Preview only: no writes to business tables. Use a dedicated connection.
-- For an approved cleanup, keep the connection open for the separate apply script.
SET SESSION time_zone = '+08:00';
DROP TEMPORARY TABLE IF EXISTS reminder_review;
CREATE TEMPORARY TABLE reminder_review ENGINE=InnoDB AS
SELECT n.id, n.user_id, n.event_key, l.execution_id, l.task_id, l.scheduled_at, l.started_at,
       ROW_NUMBER() OVER (PARTITION BY l.user_id,l.task_id,l.scheduled_at ORDER BY l.started_at,l.execution_id) AS position_in_group,
       COUNT(*) OVER (PARTITION BY l.user_id,l.task_id,l.scheduled_at) AS group_size
FROM studyflow_task_execution_logs l
JOIN studyflow_notifications n ON n.id=l.notification_id AND n.user_id=l.user_id AND n.related_id=l.task_id
WHERE l.user_id=1 AND l.trigger_type='scheduled' AND l.retry_count=0 AND l.execution_status='SUCCESS'
  AND l.logical_id IS NULL
  AND l.started_at BETWEEN FROM_UNIXTIME(1798390780.127) AND FROM_UNIXTIME(1798392765.471)
  AND ((l.task_id='22c832bb-671d-42b0-bdfb-c1fc5a47d78b' AND l.scheduled_at='2026-12-28 04:01:00.000')
    OR (l.task_id='b422e180-7879-4d7f-840f-c5f3e5c58c9c' AND l.scheduled_at='2026-12-28 06:00:00.000'))
  AND n.event_type='REMINDER' AND n.event_key=CONCAT('REMINDER:',l.execution_id)
  AND n.visible=TRUE AND n.deleted_at IS NULL AND n.read_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM studyflow_notification_delivery d WHERE d.message_id=n.id);

SELECT task_id,scheduled_at,COUNT(*) AS matched,MAX(IF(position_in_group=1,id,NULL)) AS keep_id
FROM reminder_review GROUP BY task_id,scheduled_at;
SELECT COUNT(*) AS candidates, COUNT(DISTINCT id) AS distinct_candidates
FROM reminder_review WHERE group_size=133 AND position_in_group>1;
SELECT id,event_key,execution_id,task_id,scheduled_at,started_at
FROM reminder_review WHERE group_size=133 AND position_in_group>1 ORDER BY task_id,position_in_group;
