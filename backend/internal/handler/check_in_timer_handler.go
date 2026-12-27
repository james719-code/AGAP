package handler

import (
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/travelingsalesman/agap/backend/internal/domain"
	"github.com/travelingsalesman/agap/backend/internal/middleware"
	"github.com/travelingsalesman/agap/backend/internal/platform/response"
	"github.com/travelingsalesman/agap/backend/internal/service"
)

type CheckInTimerHandler struct {
	timers service.CheckInTimerService
}

func NewCheckInTimerHandler(timers service.CheckInTimerService) *CheckInTimerHandler {
	return &CheckInTimerHandler{timers: timers}
}

// Routes are mounted at /check-in-timers behind JWT authentication.
func (h *CheckInTimerHandler) Routes(r chi.Router) {
	r.Get("/", h.Latest)
	r.Post("/", h.Arm)
	r.Post("/{uuid}/check-in", h.end(domain.CheckInCheckedIn))
	r.Post("/{uuid}/cancel", h.end(domain.CheckInCancelled))
	r.Put("/{uuid}/extend", h.Extend)
	r.Put("/{uuid}/location", h.Move)
}

func (h *CheckInTimerHandler) Latest(w http.ResponseWriter, r *http.Request) {
	if user := h.user(w, r); user != nil {
		timer, err := h.timers.Latest(r.Context(), user.UserID)
		h.reply(w, r, timer, http.StatusOK, err)
	}
}

func (h *CheckInTimerHandler) Arm(w http.ResponseWriter, r *http.Request) {
	user := h.user(w, r)
	if user == nil {
		return
	}
	if user.Role != domain.RoleCitizen {
		response.JSONError(w, http.StatusForbidden, domain.ErrCheckInNotAllowed.Error())
		return
	}
	var req domain.ArmCheckInRequest
	if !decode(w, r, &req) {
		return
	}
	timer, created, err := h.timers.Arm(r.Context(), user.UserID, &req)
	status := http.StatusOK
	if created {
		status = http.StatusCreated
	}
	h.reply(w, r, timer, status, err)
}

func (h *CheckInTimerHandler) end(status domain.CheckInStatus) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if user := h.user(w, r); user != nil {
			timer, err := h.timers.End(r.Context(), user.UserID, chi.URLParam(r, "uuid"), status)
			h.reply(w, r, timer, http.StatusOK, err)
		}
	}
}

func (h *CheckInTimerHandler) Extend(w http.ResponseWriter, r *http.Request) {
	var req struct {
		DueAt string `json:"due_at"`
	}
	if user := h.user(w, r); user != nil && decode(w, r, &req) {
		timer, err := h.timers.Extend(r.Context(), user.UserID, chi.URLParam(r, "uuid"), req.DueAt)
		h.reply(w, r, timer, http.StatusOK, err)
	}
}

func (h *CheckInTimerHandler) Move(w http.ResponseWriter, r *http.Request) {
	var req domain.CheckInPosition
	if user := h.user(w, r); user != nil && decode(w, r, &req) {
		timer, err := h.timers.Move(r.Context(), user.UserID, chi.URLParam(r, "uuid"), &req)
		h.reply(w, r, timer, http.StatusOK, err)
	}
}

func (h *CheckInTimerHandler) user(w http.ResponseWriter, r *http.Request) *domain.AuthClaims {
	claims, ok := middleware.GetClaims(r.Context())
	if !ok || claims == nil || claims.UserID == 0 {
		response.JSONError(w, http.StatusUnauthorized, "User identity required")
		return nil
	}
	return claims
}

func decode(w http.ResponseWriter, r *http.Request, target any) bool {
	if err := json.NewDecoder(r.Body).Decode(target); err != nil {
		response.JSONError(w, http.StatusBadRequest, "Invalid JSON payload")
		return false
	}
	return true
}

type checkInTimerView struct {
	ReportUUID         string               `json:"report_uuid"`
	TransportToken     string               `json:"transport_token"`
	Status             domain.CheckInStatus `json:"status"`
	DueAt              time.Time            `json:"due_at"`
	RaiseAt            time.Time            `json:"raise_at"`
	EmergencyType      string               `json:"emergency_type"`
	Note               string               `json:"note"`
	Latitude           *float64             `json:"latitude"`
	Longitude          *float64             `json:"longitude"`
	GPSAccuracyMeters  *float64             `json:"gps_accuracy_meters"`
	LocationObservedAt *time.Time           `json:"location_observed_at"`
	IncidentID         *int64               `json:"incident_id"`
	CreatedAt          time.Time            `json:"created_at"`
	ClosedAt           *time.Time           `json:"closed_at"`
}

var checkInCodes = map[error]string{
	domain.ErrCheckInActive:   "TIMER_ACTIVE",
	domain.ErrCheckInIDsInUse: "IDS_IN_USE",
	domain.ErrCheckInRaised:   "SOS_ALREADY_RAISED",
	domain.ErrCheckInClosed:   "TIMER_CLOSED",
}

func (h *CheckInTimerHandler) reply(w http.ResponseWriter, r *http.Request, timer *domain.CheckInTimer, status int, err error) {
	body := map[string]any{"timer": nil}
	var invalid service.CheckInInputError
	switch {
	case err == nil:
	case errors.As(err, &invalid):
		response.JSONError(w, http.StatusBadRequest, invalid.Error())
		return
	case errors.Is(err, domain.ErrNotFound):
		response.JSONError(w, http.StatusNotFound, "Check-in timer not found")
		return
	case checkInCodes[err] != "":
		status = http.StatusConflict
		body["code"], body["error"] = checkInCodes[err], err.Error()
	default:
		h.fail(w, err)
		return
	}
	running, lastRun, err := h.timers.WorkerStatus(r.Context())
	if err != nil {
		h.fail(w, err)
		return
	}
	if timer != nil {
		view := checkInTimerView{ReportUUID: timer.ReportUUID, TransportToken: timer.TransportToken, Status: timer.Status,
			DueAt: timer.DueAt, RaiseAt: timer.RaiseAt, EmergencyType: timer.EmergencyType, Note: timer.Note,
			Latitude: timer.Latitude, Longitude: timer.Longitude, GPSAccuracyMeters: timer.GPSAccuracyMeters,
			LocationObservedAt: timer.LocationObservedAt, IncidentID: timer.IncidentID, CreatedAt: timer.CreatedAt, ClosedAt: timer.ClosedAt}
		if view.Status == domain.CheckInRaising {
			view.Status = domain.CheckInRaised
		}
		body["timer"] = view
	}
	body["server_timer"] = map[string]any{"running": running, "last_run_at": lastRun}
	body["grace_seconds"] = int(service.CheckInGrace.Seconds())
	body["server_time"] = time.Now().UTC().Truncate(time.Millisecond)
	response.JSONResponse(w, status, body)
}

func (h *CheckInTimerHandler) fail(w http.ResponseWriter, err error) {
	slog.Error("Check-in timer request failed", "error", err)
	response.JSONError(w, http.StatusInternalServerError, "The check-in timer is temporarily unavailable")
}
