package repository

import (
	"context"
	"time"

	"github.com/travelingsalesman/agap/backend/internal/domain"
)

type CheckInTimerRepository interface {
	// Arm stores the timer unless its IDs were used or the citizen has an active one.
	Arm(ctx context.Context, timer *domain.CheckInTimer) (created bool, err error)
	Get(ctx context.Context, reportUUID string, userID int64) (*domain.CheckInTimer, error)
	// Latest and Active return nil when there is none.
	Latest(ctx context.Context, userID int64) (*domain.CheckInTimer, error)
	Active(ctx context.Context, userID int64) (*domain.CheckInTimer, error)

	// ClaimIfSent moves an armed timer to RAISING when its SOS already exists, for example sent by the phone.
	ClaimIfSent(ctx context.Context, id int64) error
	// The changes below apply only while the timer is armed.
	Close(ctx context.Context, id int64, status domain.CheckInStatus) error
	Extend(ctx context.Context, id int64, dueAt, raiseAt time.Time) error
	Move(ctx context.Context, id int64, latitude, longitude float64, accuracy *float64, observedAt time.Time) error

	ListDue(ctx context.Context, now time.Time, limit int) ([]*domain.CheckInTimer, error)
	ClaimDue(ctx context.Context, id int64, now time.Time) (bool, error)
	// Finish links the incident, gives it to the citizen, and explains an SOS that has no description.
	// It returns domain.ErrUnauthorized when the incident belongs to someone else.
	Finish(ctx context.Context, timer *domain.CheckInTimer, incidentID, reportID int64, description string) error
	// Postpone moves a failing timer behind the others.
	Postpone(ctx context.Context, id int64) error

	RecordRun(ctx context.Context, at time.Time) error
	LastRun(ctx context.Context) (*time.Time, error)
}
