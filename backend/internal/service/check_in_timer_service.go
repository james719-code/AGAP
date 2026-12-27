package service

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"regexp"
	"strings"
	"time"
	"unicode/utf16"

	"github.com/travelingsalesman/agap/backend/internal/domain"
	"github.com/travelingsalesman/agap/backend/internal/repository"
)

const (
	CheckInGrace          = 5 * time.Minute
	checkInLongest        = 24 * time.Hour
	checkInClockAllowance = 5 * time.Minute
	checkInNoteLimit      = 500
	checkInInterval       = 30 * time.Second
	// After this long without a finished run, clients must not rely on the worker.
	checkInWorkerSilence = 5 * time.Minute
	checkInBatch         = 50
)

// CheckInInputError is a mistake in the request; its text is safe to show.
type CheckInInputError string

func (e CheckInInputError) Error() string { return string(e) }

// CheckInTimerService holds citizens' check-in timers and raises an SOS for each missed one.
type CheckInTimerService interface {
	// Arm returns the citizen's relevant timer along with any domain.ErrCheckIn* error.
	Arm(ctx context.Context, userID int64, req *domain.ArmCheckInRequest) (timer *domain.CheckInTimer, created bool, err error)
	Latest(ctx context.Context, userID int64) (*domain.CheckInTimer, error)
	End(ctx context.Context, userID int64, reportUUID string, status domain.CheckInStatus) (*domain.CheckInTimer, error)
	Extend(ctx context.Context, userID int64, reportUUID, dueAt string) (*domain.CheckInTimer, error)
	Move(ctx context.Context, userID int64, reportUUID string, position *domain.CheckInPosition) (*domain.CheckInTimer, error)
	// WorkerStatus reports whether missed timers are really being raised.
	WorkerStatus(ctx context.Context) (running bool, lastRun *time.Time, err error)
	RunDue(ctx context.Context) (raised, failed int, err error)
	StartWorker(ctx context.Context)
}

type checkInTimerService struct {
	repo    repository.CheckInTimerRepository
	users   repository.UserRepository
	reports ReportService
}

func NewCheckInTimerService(repo repository.CheckInTimerRepository, users repository.UserRepository, reports ReportService) CheckInTimerService {
	return &checkInTimerService{repo: repo, users: users, reports: reports}
}

var checkInKey = regexp.MustCompile(`^[a-z0-9_-]{1,128}$`)

func checkInID(value, field string) (string, error) {
	// Reports are matched on these IDs with their case kept, so another spelling would make a second incident.
	if !checkInKey.MatchString(value) {
		return "", CheckInInputError("Invalid " + field + ": use lower-case letters, digits, _ and -")
	}
	return value, nil
}

func checkInDue(value string) (time.Time, error) {
	due, err := time.Parse(time.RFC3339, value)
	if err != nil {
		return due, CheckInInputError("due_at must be a time that includes a time zone")
	}
	due = due.UTC().Truncate(time.Millisecond)
	ahead := time.Until(due)
	if ahead <= 0 {
		return due, CheckInInputError("due_at must be in the future")
	}
	if ahead > checkInLongest+checkInClockAllowance {
		return due, CheckInInputError("due_at must be within 24 hours")
	}
	return due, nil
}

// checkInPosition returns nil when there is no usable position.
func checkInPosition(position *domain.CheckInPosition) (*domain.CheckInTimer, error) {
	latitude, longitude := position.Latitude, position.Longitude
	if latitude == nil && longitude == nil {
		return nil, nil
	}
	if latitude == nil || longitude == nil || *latitude < -90 || *latitude > 90 || *longitude < -180 || *longitude > 180 {
		return nil, CheckInInputError("Invalid latitude or longitude")
	}
	if accuracy := position.GPSAccuracyMeters; accuracy != nil && (*accuracy < 0 || *accuracy > 100000) {
		return nil, CheckInInputError("Invalid gps_accuracy_meters")
	}
	observed := time.Now().UTC()
	if position.LocationObservedAt != nil {
		value, err := time.Parse(time.RFC3339, *position.LocationObservedAt)
		if err != nil {
			return nil, CheckInInputError("location_observed_at must be a time that includes a time zone")
		}
		// A future time would block every later position.
		if value.Before(observed) {
			observed = value.UTC()
		}
	}
	// 0,0 is what a phone reports when it has no position.
	if *latitude == 0 && *longitude == 0 {
		return nil, nil
	}
	return &domain.CheckInTimer{Latitude: latitude, Longitude: longitude, GPSAccuracyMeters: position.GPSAccuracyMeters,
		LocationObservedAt: &observed}, nil
}

func (s *checkInTimerService) Arm(ctx context.Context, userID int64, req *domain.ArmCheckInRequest) (*domain.CheckInTimer, bool, error) {
	timer, err := checkInPosition(&req.CheckInPosition)
	if err != nil {
		return nil, false, err
	}
	if timer == nil {
		timer = &domain.CheckInTimer{}
	}
	timer.UserID = userID
	if timer.ReportUUID, err = checkInID(req.ReportUUID, "report_uuid"); err != nil {
		return nil, false, err
	}
	if timer.TransportToken, err = checkInID(req.TransportToken, "transport_token"); err != nil {
		return nil, false, err
	}
	switch domain.IncidentType(req.EmergencyType) {
	case domain.IncidentTypeCrime, domain.IncidentTypeMedical, domain.IncidentTypeAccident, domain.IncidentTypeDisaster, domain.IncidentTypeFire:
		timer.EmergencyType = req.EmergencyType
	default:
		return nil, false, CheckInInputError("Invalid emergency_type")
	}
	// Counted as the hosted API and the phone count, in UTF-16 units.
	if len(utf16.Encode([]rune(req.Note))) > checkInNoteLimit {
		return nil, false, CheckInInputError("Invalid note")
	}
	timer.Note = strings.TrimSpace(req.Note)
	if timer.DueAt, err = checkInDue(req.DueAt); err != nil {
		return nil, false, err
	}
	timer.RaiseAt = timer.DueAt.Add(CheckInGrace)

	created, err := s.repo.Arm(ctx, timer)
	if err != nil {
		return nil, false, err
	}
	same, err := s.repo.Get(ctx, timer.ReportUUID, userID)
	if err != nil {
		return nil, false, err
	}
	if same != nil && same.TransportToken == timer.TransportToken {
		if created || same.Status == domain.CheckInArmed {
			return same, created, nil
		}
		return same, false, endedError(same)
	}
	active, err := s.repo.Active(ctx, userID)
	if err != nil {
		return nil, false, err
	}
	if active != nil {
		return active, false, domain.ErrCheckInActive
	}
	return nil, false, domain.ErrCheckInIDsInUse
}

func (s *checkInTimerService) Latest(ctx context.Context, userID int64) (*domain.CheckInTimer, error) {
	return s.repo.Latest(ctx, userID)
}

func endedError(timer *domain.CheckInTimer) error {
	if timer.Status == domain.CheckInRaising || timer.Status == domain.CheckInRaised {
		return domain.ErrCheckInRaised
	}
	return domain.ErrCheckInClosed
}

// change applies an owner's request to an armed timer and returns the timer as it then stands.
func (s *checkInTimerService) change(ctx context.Context, userID int64, reportUUID string, apply func(*domain.CheckInTimer) error) (*domain.CheckInTimer, error) {
	timer, err := s.repo.Get(ctx, reportUUID, userID)
	if err != nil {
		return nil, err
	}
	if timer == nil {
		return nil, domain.ErrNotFound
	}
	if timer.Status == domain.CheckInArmed {
		// The phone may already have sent this SOS itself, online or through a relay.
		if err := s.repo.ClaimIfSent(ctx, timer.ID); err != nil {
			return nil, err
		}
		if err := apply(timer); err != nil {
			return nil, err
		}
		if timer, err = s.repo.Get(ctx, reportUUID, userID); err != nil || timer == nil {
			return nil, errors.Join(err, domain.ErrNotFound)
		}
	}
	if timer.Status == domain.CheckInRaising {
		if err := s.raise(ctx, timer); err != nil {
			slog.Error("Check-in timer could not raise its SOS yet", "timer_id", timer.ID, "error", err)
		} else if finished, err := s.repo.Get(ctx, reportUUID, userID); err == nil && finished != nil {
			timer = finished
		}
	}
	return timer, nil
}

func (s *checkInTimerService) End(ctx context.Context, userID int64, reportUUID string, status domain.CheckInStatus) (*domain.CheckInTimer, error) {
	timer, err := s.change(ctx, userID, reportUUID, func(timer *domain.CheckInTimer) error {
		return s.repo.Close(ctx, timer.ID, status)
	})
	if err != nil {
		return nil, err
	}
	if timer.Status == domain.CheckInArmed {
		// The phone's SOS arrived between the two steps above.
		return s.End(ctx, userID, reportUUID, status)
	}
	if err := endedError(timer); err == domain.ErrCheckInRaised {
		return timer, err
	}
	return timer, nil
}

func (s *checkInTimerService) Extend(ctx context.Context, userID int64, reportUUID, dueAt string) (*domain.CheckInTimer, error) {
	return s.armedChange(ctx, userID, reportUUID, func(timer *domain.CheckInTimer) error {
		due, err := checkInDue(dueAt)
		if err != nil {
			return err
		}
		if due.Before(timer.DueAt) {
			return CheckInInputError("due_at must not be earlier than the current time")
		}
		return s.repo.Extend(ctx, timer.ID, due, due.Add(CheckInGrace))
	})
}

func (s *checkInTimerService) Move(ctx context.Context, userID int64, reportUUID string, position *domain.CheckInPosition) (*domain.CheckInTimer, error) {
	return s.armedChange(ctx, userID, reportUUID, func(timer *domain.CheckInTimer) error {
		place, err := checkInPosition(position)
		if err != nil {
			return err
		}
		if place == nil {
			return CheckInInputError("A position is required")
		}
		return s.repo.Move(ctx, timer.ID, *place.Latitude, *place.Longitude, place.GPSAccuracyMeters, *place.LocationObservedAt)
	})
}

func (s *checkInTimerService) armedChange(ctx context.Context, userID int64, reportUUID string, apply func(*domain.CheckInTimer) error) (*domain.CheckInTimer, error) {
	timer, err := s.change(ctx, userID, reportUUID, apply)
	if err != nil {
		return nil, err
	}
	if timer.Status != domain.CheckInArmed {
		return timer, endedError(timer)
	}
	return timer, nil
}

func (s *checkInTimerService) WorkerStatus(ctx context.Context) (bool, *time.Time, error) {
	lastRun, err := s.repo.LastRun(ctx)
	if err != nil || lastRun == nil {
		return false, nil, err
	}
	return time.Since(*lastRun) < checkInWorkerSilence, lastRun, nil
}

var philippineTime = time.FixedZone("PHT", 8*60*60)

func missedDescription(timer *domain.CheckInTimer, status domain.AccountStatus) string {
	local := func(value time.Time) string {
		return value.In(philippineTime).Format("2006-01-02 15:04") + " (Philippine time)"
	}
	parts := []string{fmt.Sprintf("Missed check-in. The person did not check in by %s.", local(timer.DueAt))}
	if timer.Note != "" {
		parts = append(parts, "Note: "+timer.Note)
	}
	if timer.LocationObservedAt != nil {
		parts = append(parts, fmt.Sprintf("Last position recorded %s.", local(*timer.LocationObservedAt)))
	} else {
		parts = append(parts, "No position was available.")
	}
	if status != domain.AccountStatusApproved {
		parts = append(parts, "The account was no longer approved when the timer ran out, so the person may not have been able to check in.")
	}
	return strings.Join(parts, " ")
}

// raise sends a claimed timer's SOS through the normal report path. It is safe to repeat and to
// run twice at once: the report IDs allow one incident, and the timer stays RAISING until then.
func (s *checkInTimerService) raise(ctx context.Context, timer *domain.CheckInTimer) error {
	user, err := s.users.GetUserByID(ctx, timer.UserID)
	if err != nil {
		return err
	}
	description := missedDescription(timer, user.AccountStatus)
	err = s.submit(ctx, timer, user, timer.ReportUUID, timer.TransportToken, description)
	if errors.Is(err, domain.ErrUnauthorized) {
		// Another account already holds the timer's IDs. These are still the same on every retry.
		spare := func(value string) string { return value[:min(len(value), 100)] + "-check-in" }
		err = s.submit(ctx, timer, user, spare(timer.ReportUUID), spare(timer.TransportToken), description)
	}
	return err
}

func (s *checkInTimerService) submit(ctx context.Context, timer *domain.CheckInTimer, user *domain.User, reportUUID, token, description string) error {
	source := domain.LocationSourceGPS
	if timer.Latitude == nil {
		source = domain.LocationSourceUnknown
	}
	send := func() (*domain.IncidentReport, error) {
		return s.reports.CreateOrEnrichReport(ctx, &domain.CreateReportRequest{
			ReportUUID: reportUUID, TransportToken: token, ReporterDeviceID: user.DeviceID,
			SubmissionType: "CHECK_IN_TIMER", SubjectRelation: "SELF", EmergencyType: timer.EmergencyType, Subtype: "GENERAL",
			Description: description, PeopleAffected: 1, LocationSource: source,
			Latitude: timer.Latitude, Longitude: timer.Longitude, GPSAccuracyMeters: timer.GPSAccuracyMeters,
			LocationObservedAt: timer.LocationObservedAt, OriginChannel: "ONLINE",
		}, &user.ID)
	}
	report, err := send()
	if err != nil && !errors.Is(err, domain.ErrUnauthorized) {
		// The same SOS arriving at this moment from the phone or another worker makes one of the two fail.
		report, err = send()
	}
	if err != nil {
		return err
	}
	if report.IncidentID == nil {
		return errors.New("the report has no incident")
	}
	return s.repo.Finish(ctx, timer, *report.IncidentID, report.ID, description)
}

func (s *checkInTimerService) RunDue(ctx context.Context) (raised, failed int, err error) {
	for {
		due, err := s.repo.ListDue(ctx, time.Now(), checkInBatch)
		if err != nil {
			return raised, failed, err
		}
		for _, timer := range due {
			if timer.Status == domain.CheckInArmed {
				claimed, err := s.repo.ClaimDue(ctx, timer.ID, time.Now())
				if err == nil && !claimed {
					continue
				}
				if err != nil {
					failed++
					slog.Error("Check-in timer could not be claimed", "timer_id", timer.ID, "error", err)
					continue
				}
			}
			if err := s.raise(ctx, timer); err != nil {
				failed++
				slog.Error("Check-in timer could not raise its SOS yet", "timer_id", timer.ID, "error", err)
				_ = s.repo.Postpone(ctx, timer.ID)
				continue
			}
			raised++
		}
		if len(due) < checkInBatch || failed > 0 {
			break
		}
	}
	if failed == 0 {
		err = s.repo.RecordRun(ctx, time.Now())
	}
	return raised, failed, err
}

func (s *checkInTimerService) StartWorker(ctx context.Context) {
	run := func() {
		if raised, _, err := s.RunDue(ctx); err != nil {
			slog.Error("Check-in timer run failed", "error", err)
		} else if raised > 0 {
			slog.Info("Raised an SOS for missed check-ins", "count", raised)
		}
	}
	slog.Info("Starting check-in timer worker", "interval", checkInInterval)
	go func() {
		ticker := time.NewTicker(checkInInterval)
		defer ticker.Stop()
		run()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				run()
			}
		}
	}()
}
