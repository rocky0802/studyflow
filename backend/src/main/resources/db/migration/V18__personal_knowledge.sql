CREATE TABLE knowledge_base (
  id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, name VARCHAR(80) NOT NULL,
  description VARCHAR(500) NOT NULL, category VARCHAR(40) NOT NULL, icon VARCHAR(20) NOT NULL,
  tags VARCHAR(500) NOT NULL, pinned BOOLEAN NOT NULL, embedding_model_id VARCHAR(36) NOT NULL,
  rerank_model_id VARCHAR(36) NOT NULL, chat_model_id VARCHAR(36) NOT NULL,
  chunk_size INT NOT NULL, chunk_overlap INT NOT NULL, split_strategy VARCHAR(20) NOT NULL,
  top_k INT NOT NULL, similarity_threshold DOUBLE, strategy VARCHAR(20) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE INDEX kb_owner ON knowledge_base(user_id,pinned,updated_at);

CREATE TABLE knowledge_document (
  id VARCHAR(36) PRIMARY KEY, knowledge_base_id VARCHAR(36) NOT NULL, user_id BIGINT NOT NULL,
  attachment_id VARCHAR(36) NOT NULL, name VARCHAR(240) NOT NULL, source_type VARCHAR(24) NOT NULL,
  source_id VARCHAR(64), file_type VARCHAR(12) NOT NULL, mime_type VARCHAR(100) NOT NULL,
  file_size BIGINT NOT NULL, content_hash CHAR(64) NOT NULL, extracted_text MEDIUMTEXT,
  parsed BOOLEAN NOT NULL, reparse BOOLEAN NOT NULL, scan_pdf BOOLEAN NOT NULL, status VARCHAR(20) NOT NULL, progress INT NOT NULL, chunk_count INT NOT NULL,
  index_version VARCHAR(36) NOT NULL, collection_name VARCHAR(100), model_key VARCHAR(64), dimension INT,
  error_message VARCHAR(500), notice VARCHAR(500), lease_until TIMESTAMP(3), batch_id VARCHAR(36),
  created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
  UNIQUE(knowledge_base_id,content_hash), UNIQUE(index_version),
  FOREIGN KEY(knowledge_base_id) REFERENCES knowledge_base(id) ON DELETE CASCADE,
  FOREIGN KEY(attachment_id) REFERENCES studyflow_attachments(id)
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE INDEX kd_owner ON knowledge_document(user_id,knowledge_base_id,created_at);
CREATE INDEX kd_work ON knowledge_document(status,lease_until,updated_at);
CREATE INDEX kd_attachment ON knowledge_document(attachment_id);

CREATE TABLE knowledge_chunk (
  id VARCHAR(36) PRIMARY KEY, document_id VARCHAR(36) NOT NULL, knowledge_base_id VARCHAR(36) NOT NULL,
  user_id BIGINT NOT NULL, index_version VARCHAR(36) NOT NULL, chunk_index INT NOT NULL,
  page_number INT, section VARCHAR(240), content TEXT NOT NULL, token_estimate INT NOT NULL,
  UNIQUE(document_id,index_version,chunk_index),
  FOREIGN KEY(document_id) REFERENCES knowledge_document(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE INDEX kc_owner ON knowledge_chunk(user_id,knowledge_base_id,document_id);

CREATE TABLE knowledge_vector_cleanup (
  index_version VARCHAR(36) PRIMARY KEY, collection_name VARCHAR(100) NOT NULL, user_id BIGINT NOT NULL,
  knowledge_base_id VARCHAR(36) NOT NULL, document_id VARCHAR(36) NOT NULL, retry_at TIMESTAMP(3) NOT NULL
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE INDEX kvc_retry ON knowledge_vector_cleanup(retry_at);

CREATE TABLE knowledge_turn (
  message_id VARCHAR(36) PRIMARY KEY, user_id BIGINT NOT NULL, selection_json TEXT NOT NULL,
  sources_json TEXT NOT NULL, latency_ms BIGINT NOT NULL, created_at TIMESTAMP(3) NOT NULL,
  FOREIGN KEY(message_id) REFERENCES chat_messages(id) ON DELETE CASCADE
) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE INDEX kt_owner ON knowledge_turn(user_id,created_at);
