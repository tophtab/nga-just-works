-- Idempotent initial migration; only the anonymous installation state is stored.
CREATE TABLE IF NOT EXISTS installations (
  id_hash TEXT PRIMARY KEY NOT NULL
    CHECK (length(id_hash) = 64 AND id_hash NOT GLOB '*[^0-9a-f]*'),
  appearance TEXT,
  sequence INTEGER NOT NULL
    CHECK (typeof(sequence) = 'integer' AND sequence BETWEEN 1 AND 9007199254740991),
  last_seen INTEGER NOT NULL
    CHECK (typeof(last_seen) = 'integer' AND last_seen BETWEEN 0 AND 9007199254740991),
  opted_out INTEGER NOT NULL CHECK (opted_out IN (0, 1)),
  CHECK ((opted_out = 0 AND appearance IS NOT NULL AND appearance IN ('classic', 'miuix'))
      OR (opted_out = 1 AND appearance IS NULL))
);
CREATE INDEX IF NOT EXISTS installations_last_seen ON installations(last_seen);
