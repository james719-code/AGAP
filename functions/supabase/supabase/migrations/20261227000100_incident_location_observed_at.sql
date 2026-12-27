-- When the current incident position was recorded, so a location update that
-- arrives late over the mesh cannot replace a newer one. NULL means the position
-- still dates from event_timestamp.
ALTER TABLE agap.incidents ADD COLUMN IF NOT EXISTS location_observed_at TEXT;
