-- Check-in timers. If nobody checks in by raise_at (due_at plus the grace period),
-- the server raises one SOS with the report_uuid and transport_token stored here.
-- RAISING is claimed but not finished: a worker that stopped halfway is resumed from it.
CREATE TABLE check_in_timers (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    report_uuid TEXT NOT NULL UNIQUE,
    transport_token TEXT NOT NULL UNIQUE,
    emergency_type TEXT NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    due_at TEXT NOT NULL,
    raise_at TEXT NOT NULL,
    latitude REAL,
    longitude REAL,
    gps_accuracy_meters REAL,
    location_observed_at TEXT,
    status TEXT NOT NULL DEFAULT 'ARMED' CHECK (status IN ('ARMED', 'RAISING', 'RAISED', 'CHECKED_IN', 'CANCELLED')),
    incident_id INTEGER REFERENCES incidents(id) ON DELETE SET NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ','now')),
    closed_at TEXT
);

CREATE UNIQUE INDEX idx_check_in_timers_one_active_per_user ON check_in_timers(user_id) WHERE status IN ('ARMED', 'RAISING');
CREATE INDEX idx_check_in_timers_due ON check_in_timers(status, raise_at);
CREATE INDEX idx_check_in_timers_user ON check_in_timers(user_id, id);

-- When the timer worker last finished a run, so clients can be told whether timers really run.
CREATE TABLE check_in_worker (
    name TEXT PRIMARY KEY,
    last_run_at TEXT NOT NULL
);
