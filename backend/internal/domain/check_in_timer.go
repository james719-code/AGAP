package domain

import (
	"errors"
	"time"
)

type CheckInStatus string

const (
	CheckInArmed CheckInStatus = "ARMED"
	// CheckInRaising is claimed but not finished: a worker that stopped halfway is resumed from it.
	CheckInRaising   CheckInStatus = "RAISING"
	CheckInRaised    CheckInStatus = "RAISED"
	CheckInCheckedIn CheckInStatus = "CHECKED_IN"
	CheckInCancelled CheckInStatus = "CANCELLED"
)

// CheckInTimer raises one SOS, with these IDs, if its owner does not check in by RaiseAt.
type CheckInTimer struct {
	ID                 int64
	UserID             int64
	ReportUUID         string
	TransportToken     string
	EmergencyType      string
	Note               string
	DueAt              time.Time
	RaiseAt            time.Time
	Latitude           *float64
	Longitude          *float64
	GPSAccuracyMeters  *float64
	LocationObservedAt *time.Time
	Status             CheckInStatus
	IncidentID         *int64
	CreatedAt          time.Time
	ClosedAt           *time.Time
}

type CheckInPosition struct {
	Latitude           *float64 `json:"latitude"`
	Longitude          *float64 `json:"longitude"`
	GPSAccuracyMeters  *float64 `json:"gps_accuracy_meters"`
	LocationObservedAt *string  `json:"location_observed_at"`
}

type ArmCheckInRequest struct {
	ReportUUID     string `json:"report_uuid"`
	TransportToken string `json:"transport_token"`
	EmergencyType  string `json:"emergency_type"`
	Note           string `json:"note"`
	DueAt          string `json:"due_at"`
	CheckInPosition
}

var (
	ErrCheckInActive     = errors.New("Another check-in timer is already set")
	ErrCheckInIDsInUse   = errors.New("Use a new report_uuid and transport_token")
	ErrCheckInRaised     = errors.New("The SOS was already sent. Responders have not been told you are safe.")
	ErrCheckInClosed     = errors.New("This check-in timer has already ended")
	ErrUserHasCheckIn    = errors.New("This account has an active check-in timer. Try again after it ends.")
	ErrCheckInNotAllowed = errors.New("Only citizens can set a check-in timer")
)
