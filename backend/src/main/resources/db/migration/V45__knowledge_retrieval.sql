ALTER TABLE knowledge_document ADD COLUMN recovery_count INT NOT NULL DEFAULT 0;
ALTER TABLE knowledge_chunk ADD COLUMN token_count INT NULL, ADD COLUMN content_hash CHAR(64) NULL;

CREATE TABLE knowledge_retrieval_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  user_id BIGINT NOT NULL, knowledge_base_id VARCHAR(36) NOT NULL,
  strategy VARCHAR(20) NOT NULL, embedding_model_id VARCHAR(36), rerank_model_id VARCHAR(36),
  hit_count INT NOT NULL, latency_ms BIGINT NOT NULL, created_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE,
  FOREIGN KEY(knowledge_base_id) REFERENCES knowledge_base(id) ON DELETE CASCADE,
  INDEX krl_owner(user_id,created_at), INDEX krl_base(knowledge_base_id,created_at)
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
