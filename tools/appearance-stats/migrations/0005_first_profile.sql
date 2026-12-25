-- Store only the immutable first accepted report. Legacy rows remain unknown.
ALTER TABLE installations ADD COLUMN first_profile TEXT
  CHECK (first_profile IS NULL OR CASE WHEN json_valid(first_profile) THEN
    json_type(first_profile) = 'array' AND json_array_length(first_profile) = 10
    AND COALESCE(json_extract(first_profile, '$[0]') IN ('classic', 'expressive', 'miuix'), 0)
    ELSE 0 END);
