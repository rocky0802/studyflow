ALTER TABLE ai_user_preferences
  ADD COLUMN default_vision_model_id VARCHAR(36),
  ADD COLUMN default_embedding_model_id VARCHAR(36),
  ADD COLUMN default_rerank_model_id VARCHAR(36),
  ADD COLUMN default_asr_model_id VARCHAR(36),
  ADD COLUMN default_ocr_model_id VARCHAR(36),
  ADD FOREIGN KEY (default_vision_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  ADD FOREIGN KEY (default_embedding_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  ADD FOREIGN KEY (default_rerank_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  ADD FOREIGN KEY (default_asr_model_id) REFERENCES ai_models(id) ON DELETE SET NULL,
  ADD FOREIGN KEY (default_ocr_model_id) REFERENCES ai_models(id) ON DELETE SET NULL;
