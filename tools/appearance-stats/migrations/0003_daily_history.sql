-- Restore the already-deployed daily-statistics schema. Existing values remain NULL.
ALTER TABLE installations ADD COLUMN predictive_back TEXT
  CHECK (predictive_back IS NULL OR predictive_back IN ('enabled', 'disabled'));
ALTER TABLE installations ADD COLUMN auto_clear_cache TEXT
  CHECK (auto_clear_cache IS NULL OR auto_clear_cache IN ('0', '50', '100', '200'));
ALTER TABLE installations ADD COLUMN board_tabs TEXT
  CHECK (board_tabs IS NULL OR board_tabs IN ('enabled', 'disabled'));
ALTER TABLE installations ADD COLUMN auto_check_updates TEXT
  CHECK (auto_check_updates IS NULL OR auto_check_updates IN ('enabled', 'disabled'));
ALTER TABLE installations ADD COLUMN daily_history TEXT
  CHECK (daily_history IS NULL OR (length(daily_history) <= 8192 AND json_valid(daily_history) AND json_type(daily_history) = 'object'));