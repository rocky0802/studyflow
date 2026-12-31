ALTER TABLE studyflow_user_preferences
  ADD COLUMN country_code VARCHAR(8) NULL,
  ADD COLUMN province VARCHAR(120) NULL,
  ADD COLUMN city VARCHAR(120) NULL,
  ADD COLUMN city_code VARCHAR(64) NULL,
  ADD COLUMN location_source VARCHAR(16) NULL,
  ADD COLUMN location_updated_at TIMESTAMP(3) NULL;
