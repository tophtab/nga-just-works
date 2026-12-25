-- New Miuix styles live outside the legacy bottom_bar_style CHECK.
ALTER TABLE installations ADD COLUMN navigation_style TEXT
  CHECK (navigation_style IS NULL OR navigation_style = 'liquid');
