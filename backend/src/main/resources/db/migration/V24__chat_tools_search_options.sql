ALTER TABLE chat_tool_settings ADD COLUMN optimizer_style VARCHAR(16) NOT NULL DEFAULT 'SMART';
ALTER TABLE chat_tool_settings ADD COLUMN search_depth VARCHAR(16) NOT NULL DEFAULT 'basic';
ALTER TABLE chat_tool_settings ADD COLUMN language VARCHAR(16) NOT NULL DEFAULT 'all';
ALTER TABLE chat_tool_settings ADD COLUMN safe_search INT NOT NULL DEFAULT 1;
ALTER TABLE chat_tool_settings ADD COLUMN time_range VARCHAR(16) NOT NULL DEFAULT 'all';
ALTER TABLE chat_tool_settings ADD COLUMN degrade_on_failure BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE chat_messages ADD COLUMN web_search_notice VARCHAR(512);
