ALTER TABLE ai_user_preferences
  ADD COLUMN default_image_model_id VARCHAR(36) NULL,
  ADD CONSTRAINT fk_ai_preferences_image_model FOREIGN KEY (default_image_model_id) REFERENCES ai_models(id) ON DELETE SET NULL;
