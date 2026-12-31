ALTER TABLE studyflow_user_preferences
  ALTER COLUMN auto_generate_knowledge_points SET DEFAULT FALSE,
  ADD COLUMN learning_revision BIGINT NOT NULL DEFAULT 0;

-- V26 defaulted to true before automatic document processing existed. Require opt-in.
UPDATE studyflow_user_preferences SET auto_generate_knowledge_points=FALSE
WHERE auto_generate_knowledge_points=TRUE;

INSERT INTO studyflow_user_preferences(user_id)
SELECT l.user_id FROM studyflow_user_learning_profiles l LEFT JOIN studyflow_user_preferences p ON p.user_id=l.user_id
WHERE p.user_id IS NULL AND l.daily_target_minutes IS NOT NULL;
UPDATE studyflow_user_preferences p JOIN studyflow_user_learning_profiles l ON p.user_id=l.user_id
SET p.daily_study_goal_minutes=LEAST(600,GREATEST(5,ROUND(l.daily_target_minutes/5)*5))
WHERE l.daily_target_minutes IS NOT NULL AND p.daily_study_goal_minutes=60;
UPDATE studyflow_user_learning_profiles l JOIN studyflow_user_preferences p ON p.user_id=l.user_id
SET l.daily_target_minutes=p.daily_study_goal_minutes WHERE l.daily_target_minutes IS NOT NULL;

ALTER TABLE user_memory
  DROP INDEX idx_user_memory_active,
  ADD INDEX idx_user_memory_active(user_id, status, importance, updated_at);
ALTER TABLE user_memory_summary
  ADD COLUMN last_attempt BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3);
UPDATE user_memory_summary SET created_at=updated_at;

ALTER TABLE knowledge_document ADD COLUMN learning_points TEXT, ADD COLUMN points_status VARCHAR(16), ADD COLUMN points_attempt BIGINT;
ALTER TABLE studyflow_attachments ADD COLUMN learning_points TEXT, ADD COLUMN points_status VARCHAR(16), ADD COLUMN points_attempt BIGINT;
