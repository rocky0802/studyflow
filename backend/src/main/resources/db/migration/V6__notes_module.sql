CREATE TABLE IF NOT EXISTS studyflow_notes (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  folder_id BIGINT NULL,
  title VARCHAR(200) NOT NULL,
  content LONGTEXT NOT NULL,
  content_format VARCHAR(20) NOT NULL DEFAULT 'MARKDOWN',
  summary VARCHAR(500) NULL,
  source_type VARCHAR(30) NOT NULL DEFAULT 'MANUAL',
  source_id VARCHAR(64) NULL,
  is_favorite BOOLEAN NOT NULL DEFAULT FALSE,
  is_pinned BOOLEAN NOT NULL DEFAULT FALSE,
  word_count INT NOT NULL DEFAULT 0,
  version INT NOT NULL DEFAULT 1,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted_at TIMESTAMP(3) NULL,
  INDEX idx_notes_user_updated(user_id, deleted_at, updated_at),
  INDEX idx_notes_user_folder(user_id, folder_id, deleted_at),
  INDEX idx_notes_user_source(user_id, source_type, deleted_at),
  CONSTRAINT fk_notes_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_note_folders (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  parent_id BIGINT NULL,
  parent_scope BIGINT GENERATED ALWAYS AS (IFNULL(parent_id,0)) STORED,
  name VARCHAR(80) NOT NULL,
  sort_order INT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_note_folder_name(user_id, parent_scope, name),
  INDEX idx_note_folders_user_parent(user_id, parent_id),
  CONSTRAINT fk_note_folders_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

ALTER TABLE studyflow_notes
  ADD CONSTRAINT fk_notes_folder FOREIGN KEY(folder_id)
  REFERENCES studyflow_note_folders(id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS studyflow_note_tags (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  name VARCHAR(40) NOT NULL,
  color VARCHAR(20) NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_note_tag_name(user_id, name),
  CONSTRAINT fk_note_tags_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_note_tag_relations (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  note_id BIGINT NOT NULL,
  tag_id BIGINT NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_note_tag_relation(note_id, tag_id),
  INDEX idx_note_tag_relations_tag(tag_id),
  CONSTRAINT fk_note_tag_relations_note FOREIGN KEY(note_id) REFERENCES studyflow_notes(id) ON DELETE CASCADE,
  CONSTRAINT fk_note_tag_relations_tag FOREIGN KEY(tag_id) REFERENCES studyflow_note_tags(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS studyflow_note_versions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  note_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  title_snapshot VARCHAR(200) NOT NULL,
  content_snapshot LONGTEXT NOT NULL,
  content_format VARCHAR(20) NOT NULL,
  change_type VARCHAR(30) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_note_version(note_id, version_no),
  CONSTRAINT fk_note_versions_note FOREIGN KEY(note_id) REFERENCES studyflow_notes(id) ON DELETE CASCADE,
  CONSTRAINT fk_note_versions_user FOREIGN KEY(user_id) REFERENCES studyflow_users(id) ON DELETE CASCADE
);
