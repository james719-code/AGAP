-- When the current incident position was recorded, so a location update that
-- arrives late over the mesh cannot replace a newer one. NULL means the position
-- still dates from event_timestamp.
ALTER TABLE incidents ADD COLUMN location_observed_at TEXT;
