package sqlite

import (
	"context"
	"database/sql"
	"errors"
	"time"

	"github.com/travelingsalesman/agap/backend/internal/domain"
	"github.com/travelingsalesman/agap/backend/internal/repository"
)

type checkInTimerRepo struct {
	db *sql.DB
}

func NewCheckInTimerRepo(db *sql.DB) repository.CheckInTimerRepository {
	return &checkInTimerRepo{db: db}
}

// Fixed precision, so that times compare correctly as text.
const checkInTime = "2006-01-02T15:04:05.000Z"

func checkInStamp(value time.Time) string { return value.UTC().Format(checkInTime) }

const checkInColumns = `SELECT id, user_id, report_uuid, transport_token, emergency_type, note, due_at, raise_at,
	latitude, longitude, gps_accuracy_meters, location_observed_at, status, incident_id, created_at, closed_at
	FROM check_in_timers `

func scanCheckIn(row interface{ Scan(...any) error }) (*domain.CheckInTimer, error) {
	var timer domain.CheckInTimer
	var dueAt, raiseAt, createdAt string
	var observedAt, closedAt *string
	err := row.Scan(&timer.ID, &timer.UserID, &timer.ReportUUID, &timer.TransportToken, &timer.EmergencyType, &timer.Note, &dueAt, &raiseAt,
		&timer.Latitude, &timer.Longitude, &timer.GPSAccuracyMeters, &observedAt, &timer.Status, &timer.IncidentID, &createdAt, &closedAt)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	for _, field := range []struct {
		text   *string
		target *time.Time
	}{{&dueAt, &timer.DueAt}, {&raiseAt, &timer.RaiseAt}, {&createdAt, &timer.CreatedAt}} {
		if *field.target, err = time.Parse(time.RFC3339Nano, *field.text); err != nil {
			return nil, err
		}
	}
	for _, field := range []struct {
		text   *string
		target **time.Time
	}{{observedAt, &timer.LocationObservedAt}, {closedAt, &timer.ClosedAt}} {
		if field.text == nil {
			continue
		}
		value, err := time.Parse(time.RFC3339Nano, *field.text)
		if err != nil {
			return nil, err
		}
		*field.target = &value
	}
	return &timer, nil
}

func (r *checkInTimerRepo) Arm(ctx context.Context, timer *domain.CheckInTimer) (bool, error) {
	var observedAt *string
	if timer.LocationObservedAt != nil {
		value := checkInStamp(*timer.LocationObservedAt)
		observedAt = &value
	}
	token, uuid := timer.TransportToken, timer.ReportUUID
	return r.changed(ctx, `
		INSERT INTO check_in_timers (user_id, report_uuid, transport_token, emergency_type, note, due_at, raise_at,
			latitude, longitude, gps_accuracy_meters, location_observed_at)
		SELECT ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
		WHERE NOT EXISTS (SELECT 1 FROM incidents WHERE packet_hash = ? OR incident_uuid = ?)
		AND NOT EXISTS (SELECT 1 FROM incident_reports WHERE transport_token = ? OR report_uuid = ?)
		AND NOT EXISTS (SELECT 1 FROM mesh_packets WHERE packet_uuid = ? AND incident_id IS NOT NULL)
		ON CONFLICT DO NOTHING
	`, timer.UserID, uuid, token, timer.EmergencyType, timer.Note, checkInStamp(timer.DueAt), checkInStamp(timer.RaiseAt),
		timer.Latitude, timer.Longitude, timer.GPSAccuracyMeters, observedAt, token, uuid, token, uuid, token)
}

func (r *checkInTimerRepo) Get(ctx context.Context, reportUUID string, userID int64) (*domain.CheckInTimer, error) {
	return scanCheckIn(r.db.QueryRowContext(ctx, checkInColumns+`WHERE report_uuid = ? AND user_id = ?`, reportUUID, userID))
}

func (r *checkInTimerRepo) Latest(ctx context.Context, userID int64) (*domain.CheckInTimer, error) {
	return scanCheckIn(r.db.QueryRowContext(ctx, checkInColumns+`WHERE user_id = ? ORDER BY id DESC LIMIT 1`, userID))
}

func (r *checkInTimerRepo) Active(ctx context.Context, userID int64) (*domain.CheckInTimer, error) {
	return scanCheckIn(r.db.QueryRowContext(ctx, checkInColumns+`WHERE user_id = ? AND status IN ('ARMED', 'RAISING')`, userID))
}

func (r *checkInTimerRepo) changed(ctx context.Context, query string, args ...any) (bool, error) {
	result, err := r.db.ExecContext(ctx, query, args...)
	if err != nil {
		return false, err
	}
	affected, err := result.RowsAffected()
	return affected > 0, err
}

// checkInSent is true when an SOS with the timer's IDs already made an incident.
const checkInSent = `(EXISTS (SELECT 1 FROM incidents i WHERE i.packet_hash = check_in_timers.transport_token
		OR i.incident_uuid = check_in_timers.report_uuid)
	OR EXISTS (SELECT 1 FROM mesh_packets p WHERE p.packet_uuid = check_in_timers.transport_token AND p.incident_id IS NOT NULL))`

func (r *checkInTimerRepo) ClaimIfSent(ctx context.Context, id int64) error {
	_, err := r.changed(ctx, `UPDATE check_in_timers SET status = 'RAISING', updated_at = ?
		WHERE id = ? AND status = 'ARMED' AND `+checkInSent, checkInStamp(time.Now()), id)
	return err
}

func (r *checkInTimerRepo) Close(ctx context.Context, id int64, status domain.CheckInStatus) error {
	// A timer that ended well no longer needs the person's position or note.
	now := checkInStamp(time.Now())
	_, err := r.changed(ctx, `UPDATE check_in_timers SET status = ?, closed_at = ?, updated_at = ?, note = '',
		latitude = NULL, longitude = NULL, gps_accuracy_meters = NULL, location_observed_at = NULL
		WHERE id = ? AND status = 'ARMED' AND NOT `+checkInSent, string(status), now, now, id)
	return err
}

func (r *checkInTimerRepo) Extend(ctx context.Context, id int64, dueAt, raiseAt time.Time) error {
	_, err := r.changed(ctx, `UPDATE check_in_timers SET due_at = ?, raise_at = ?, updated_at = ?
		WHERE id = ? AND status = 'ARMED'`, checkInStamp(dueAt), checkInStamp(raiseAt), checkInStamp(time.Now()), id)
	return err
}

func (r *checkInTimerRepo) Move(ctx context.Context, id int64, latitude, longitude float64, accuracy *float64, observedAt time.Time) error {
	observed := checkInStamp(observedAt)
	_, err := r.changed(ctx, `UPDATE check_in_timers SET latitude = ?, longitude = ?, gps_accuracy_meters = ?,
		location_observed_at = ?, updated_at = ?
		WHERE id = ? AND status = 'ARMED' AND (location_observed_at IS NULL OR location_observed_at < ?)`,
		latitude, longitude, accuracy, observed, checkInStamp(time.Now()), id, observed)
	return err
}

func (r *checkInTimerRepo) ListDue(ctx context.Context, now time.Time, limit int) ([]*domain.CheckInTimer, error) {
	rows, err := r.db.QueryContext(ctx, checkInColumns+`WHERE status = 'RAISING' OR (status = 'ARMED' AND raise_at <= ?)
		ORDER BY updated_at, id LIMIT ?`, checkInStamp(now), limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var timers []*domain.CheckInTimer
	for rows.Next() {
		timer, err := scanCheckIn(rows)
		if err != nil {
			return nil, err
		}
		timers = append(timers, timer)
	}
	return timers, rows.Err()
}

func (r *checkInTimerRepo) ClaimDue(ctx context.Context, id int64, now time.Time) (bool, error) {
	// One statement decides between this and a check-in or extension arriving now.
	return r.changed(ctx, `UPDATE check_in_timers SET status = 'RAISING', updated_at = ?
		WHERE id = ? AND status = 'ARMED' AND raise_at <= ?`, checkInStamp(now), id, checkInStamp(now))
}

func (r *checkInTimerRepo) Finish(ctx context.Context, timer *domain.CheckInTimer, incidentID, reportID int64, description string) error {
	tx, err := r.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	now := checkInStamp(time.Now())
	owned, err := tx.ExecContext(ctx, `UPDATE incidents SET citizen_id = ?, updated_at = ?,
		description = CASE WHEN description = '' THEN ? ELSE description END
		WHERE id = ? AND (citizen_id IS NULL OR citizen_id = ?)`, timer.UserID, now, description, incidentID, timer.UserID)
	if err != nil {
		return err
	}
	if affected, err := owned.RowsAffected(); err != nil {
		return err
	} else if affected == 0 {
		return domain.ErrUnauthorized
	}
	if _, err := tx.ExecContext(ctx, `UPDATE incident_reports SET description = ?
		WHERE id = ? AND COALESCE(description, '') = ''`, description, reportID); err != nil {
		return err
	}
	if _, err := tx.ExecContext(ctx, `UPDATE check_in_timers SET status = 'RAISED', incident_id = ?, closed_at = ?, updated_at = ?
		WHERE id = ? AND status = 'RAISING'`, incidentID, now, now, timer.ID); err != nil {
		return err
	}
	return tx.Commit()
}

func (r *checkInTimerRepo) Postpone(ctx context.Context, id int64) error {
	_, err := r.changed(ctx, `UPDATE check_in_timers SET updated_at = ? WHERE id = ?`, checkInStamp(time.Now()), id)
	return err
}

const checkInWorkerName = "check-in-timers"

func (r *checkInTimerRepo) RecordRun(ctx context.Context, at time.Time) error {
	_, err := r.changed(ctx, `INSERT INTO check_in_worker (name, last_run_at) VALUES (?, ?)
		ON CONFLICT(name) DO UPDATE SET last_run_at = excluded.last_run_at`, checkInWorkerName, checkInStamp(at))
	return err
}

func (r *checkInTimerRepo) LastRun(ctx context.Context) (*time.Time, error) {
	var text string
	err := r.db.QueryRowContext(ctx, `SELECT last_run_at FROM check_in_worker WHERE name = ?`, checkInWorkerName).Scan(&text)
	if errors.Is(err, sql.ErrNoRows) {
		return nil, nil
	}
	if err != nil {
		return nil, err
	}
	at, err := time.Parse(time.RFC3339Nano, text)
	return &at, err
}
