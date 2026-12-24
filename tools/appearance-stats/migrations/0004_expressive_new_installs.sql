-- Preserve the original appearance CHECK and all existing identities/history.
-- Expressive uses appearance=classic plus ui_style=expressive; aggregation uses the effective style.
ALTER TABLE installations ADD COLUMN ui_style TEXT
  CHECK (ui_style IS NULL OR ui_style IN ('classic', 'expressive', 'miuix'));
-- Zero means unknown: never relabel pre-migration/withdrawn installations as newly installed.
ALTER TABLE installations ADD COLUMN first_seen INTEGER NOT NULL DEFAULT 0
  CHECK (typeof(first_seen) = 'integer' AND first_seen BETWEEN 0 AND 9007199254740991);