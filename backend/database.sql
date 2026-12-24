-- Run from backend/: mysql --default-character-set=utf8mb4 -u USER -p < database.sql
CREATE DATABASE IF NOT EXISTS studyflow CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE studyflow;
-- Canonical DDL lives in schema.sql; MySQL CLI SOURCE avoids two divergent copies.
SOURCE src/main/resources/schema.sql;
