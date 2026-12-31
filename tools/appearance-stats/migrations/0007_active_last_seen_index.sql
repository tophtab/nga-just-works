-- Additive composite index so admin stats queries filter active installations without post-scan filtering.
CREATE INDEX IF NOT EXISTS installations_active_last_seen ON installations(opted_out, last_seen);
