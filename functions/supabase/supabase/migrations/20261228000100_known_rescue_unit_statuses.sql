-- Migration 029 of the SQLite schema gave every unit it kept the status AVAILABLE. No server or client
-- has such a status, so these units could not be dispatched and the position of their responders was refused.
UPDATE agap.rescue_units
SET status = CASE WHEN EXISTS (
        SELECT 1 FROM agap.incident_dispatches d
        WHERE d.unit_id = rescue_units.id AND d.status IN ('ASSIGNED','ACCEPTED','EN_ROUTE','ON_SCENE')
    ) THEN 'DISPATCHED' ELSE 'IDLE' END
WHERE status NOT IN ('IDLE','DISPATCHED','OFFLINE');
