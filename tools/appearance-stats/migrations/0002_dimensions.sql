-- Additive migration: apply once after 0001_appearance.sql, before the new Worker.
-- No defaults or backfill: legacy rows keep all five dimensions unknown (NULL).
ALTER TABLE installations ADD COLUMN version_name TEXT
  CHECK (version_name IS NULL OR (
    length(version_name) BETWEEN 1 AND 64
    AND version_name NOT GLOB '*[^A-Za-z0-9._+-]*'
    AND instr(version_name, char(0)) = 0
  ));
ALTER TABLE installations ADD COLUMN bottom_bar_style TEXT
  CHECK (bottom_bar_style IS NULL OR bottom_bar_style IN ('classic', 'floating', 'os4', 'not_applicable'));
ALTER TABLE installations ADD COLUMN tablet_mode TEXT
  CHECK (tablet_mode IS NULL OR tablet_mode IN ('phone', 'tablet'));
ALTER TABLE installations ADD COLUMN tablet_split TEXT
  CHECK (tablet_split IS NULL OR tablet_split IN ('enabled', 'disabled', 'not_applicable'));
ALTER TABLE installations ADD COLUMN home_layout TEXT
  CHECK (home_layout IS NULL OR home_layout IN ('fill', 'compact', 'not_applicable'));
