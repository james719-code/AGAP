package handler_test

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/go-chi/chi/v5"
	"github.com/travelingsalesman/agap/backend/internal/domain"
	"github.com/travelingsalesman/agap/backend/internal/handler"
	"github.com/travelingsalesman/agap/backend/internal/middleware"
	"github.com/travelingsalesman/agap/backend/internal/platform/cache"
	"github.com/travelingsalesman/agap/backend/internal/repository"
	"github.com/travelingsalesman/agap/backend/internal/repository/sqlite"
	"github.com/travelingsalesman/agap/backend/internal/service"
	"github.com/travelingsalesman/agap/backend/internal/websocket"
)

const ana, ben = int64(501), int64(502)

type checkInFixture struct {
	t         *testing.T
	db        *sql.DB
	users     repository.UserRepository
	timers    service.CheckInTimerService
	reports   service.ReportService
	telemetry service.TelemetryService
	router    chi.Router
	count     int
}

type checkInReply struct {
	Code  string `json:"code"`
	Error string `json:"error"`
	Timer *struct {
		ReportUUID     string    `json:"report_uuid"`
		TransportToken string    `json:"transport_token"`
		Status         string    `json:"status"`
		Note           string    `json:"note"`
		DueAt          time.Time `json:"due_at"`
		RaiseAt        time.Time `json:"raise_at"`
		Latitude       *float64  `json:"latitude"`
		IncidentID     *int64    `json:"incident_id"`
	} `json:"timer"`
	ServerTimer struct {
		Running bool `json:"running"`
	} `json:"server_timer"`
}

func newCheckInFixture(t *testing.T) *checkInFixture {
	t.Helper()
	db, err := sqlite.Open(filepath.Join(t.TempDir(), "check_in.db"))
	if err != nil {
		t.Fatalf("open DB: %v", err)
	}
	t.Cleanup(func() { db.Close() })
	hub := websocket.NewHub()
	go hub.Run()
	f := &checkInFixture{t: t, db: db, users: sqlite.NewUserRepo(db), router: chi.NewRouter()}
	for id, name := range map[int64]string{ana: "ana", ben: "ben"} {
		f.exec(`INSERT INTO users (id, username, password_hash, role, device_id, account_status, is_verified) VALUES (?, ?, 'x', 'CITIZEN', ?, 'APPROVED', 1)`,
			id, name, "device-"+name)
	}
	f.telemetry = service.NewTelemetryService(sqlite.NewTelemetryRepo(db), nil, nil, cache.NewTTLCache(time.Minute), hub)
	f.reports = service.NewReportService(sqlite.NewReportRepository(db), sqlite.NewAgencyRepo(db), f.telemetry, hub)
	f.timers = f.worker()
	f.router.Route("/check-in-timers", handler.NewCheckInTimerHandler(f.timers).Routes)
	return f
}

func (f *checkInFixture) worker() service.CheckInTimerService {
	return service.NewCheckInTimerService(sqlite.NewCheckInTimerRepo(f.db), f.users, f.reports)
}

func (f *checkInFixture) exec(query string, args ...any) {
	f.t.Helper()
	if _, err := f.db.Exec(query, args...); err != nil {
		f.t.Fatalf("%s: %v", query, err)
	}
}

func (f *checkInFixture) call(user int64, role domain.Role, method, path string, body any, want int) checkInReply {
	f.t.Helper()
	payload, _ := json.Marshal(body)
	req := httptest.NewRequest(method, "/check-in-timers"+path, bytes.NewReader(payload))
	req = req.WithContext(context.WithValue(req.Context(), middleware.ClaimsContextKey, &domain.AuthClaims{UserID: user, Role: role}))
	rec := httptest.NewRecorder()
	f.router.ServeHTTP(rec, req)
	if rec.Code != want {
		f.t.Fatalf("%s %s: got %d, want %d: %s", method, path, rec.Code, want, rec.Body.String())
	}
	var reply checkInReply
	if err := json.Unmarshal(rec.Body.Bytes(), &reply); err != nil {
		f.t.Fatalf("reply: %v", err)
	}
	return reply
}

type fields map[string]any

func after(minutes int) string {
	return time.Now().Add(time.Duration(minutes) * time.Minute).UTC().Format(time.RFC3339Nano)
}

func (f *checkInFixture) request(values fields) fields {
	f.count++
	body := fields{"report_uuid": fmt.Sprintf("timer-%d", f.count), "transport_token": fmt.Sprintf("a%011d", f.count),
		"emergency_type": "MEDICAL", "due_at": after(60)}
	for key, value := range values {
		body[key] = value
	}
	return body
}

func (f *checkInFixture) arm(user int64, values fields) (uuid, token string) {
	f.t.Helper()
	reply := f.call(user, domain.RoleCitizen, http.MethodPost, "", f.request(values), http.StatusCreated)
	return reply.Timer.ReportUUID, reply.Timer.TransportToken
}

func (f *checkInFixture) act(user int64, method, uuid, action string, body any, want int) checkInReply {
	f.t.Helper()
	return f.call(user, domain.RoleCitizen, method, "/"+uuid+"/"+action, body, want)
}

func (f *checkInFixture) expire(uuid string) {
	f.t.Helper()
	stamp := func(minutes int) string {
		return time.Now().Add(time.Duration(minutes) * time.Minute).UTC().Format("2006-01-02T15:04:05.000Z")
	}
	f.exec(`UPDATE check_in_timers SET due_at = ?, raise_at = ? WHERE report_uuid = ?`, stamp(-6), stamp(-1), uuid)
}

func (f *checkInFixture) run() {
	f.t.Helper()
	if _, failed, err := f.timers.RunDue(context.Background()); err != nil || failed != 0 {
		f.t.Fatalf("worker: %d failed, %v", failed, err)
	}
}

func (f *checkInFixture) incidents(uuid, token string) []*domain.Incident {
	f.t.Helper()
	rows, err := f.db.Query(`SELECT id FROM incidents WHERE incident_uuid = ? OR packet_hash = ?`, uuid, token)
	if err != nil {
		f.t.Fatal(err)
	}
	var ids []int64
	for rows.Next() {
		var id int64
		if err := rows.Scan(&id); err != nil {
			f.t.Fatal(err)
		}
		ids = append(ids, id)
	}
	rows.Close()
	found := make([]*domain.Incident, 0, len(ids))
	for _, id := range ids {
		incident, err := f.telemetry.GetIncidentByID(context.Background(), id)
		if err != nil {
			f.t.Fatal(err)
		}
		found = append(found, incident)
	}
	return found
}

func (f *checkInFixture) only(uuid, token string) *domain.Incident {
	f.t.Helper()
	found := f.incidents(uuid, token)
	if len(found) != 1 {
		f.t.Fatalf("want one incident for %s, got %d", uuid, len(found))
	}
	return found[0]
}

func (f *checkInFixture) phoneReport(user int64, uuid, token string) *domain.IncidentReport {
	f.t.Helper()
	report, err := f.reports.CreateOrEnrichReport(context.Background(), &domain.CreateReportRequest{ReportUUID: uuid, TransportToken: token,
		ReporterDeviceID: map[int64]string{ana: "device-ana", ben: "device-ben"}[user], EmergencyType: "MEDICAL",
		LocationSource: domain.LocationSourceUnknown, OriginChannel: "CELLULAR"}, &user)
	if err != nil {
		f.t.Fatalf("phone report: %v", err)
	}
	return report
}

// A timer set offline is unknown to the server, so only the phone's own SOS can say what it is.
func TestCheckInTimer_PhoneOnlyKeepsDescription(t *testing.T) {
	f := newCheckInFixture(t)
	const missed = "Missed check-in. The person did not check in by 2026-12-27 21:30 (Philippine time)."
	send := func(user int64, uuid, token, description string) {
		t.Helper()
		if _, err := f.reports.CreateOrEnrichReport(context.Background(), &domain.CreateReportRequest{ReportUUID: uuid, TransportToken: token,
			ReporterDeviceID: map[int64]string{ana: "device-ana", ben: "device-ben"}[user], EmergencyType: "MEDICAL", Description: description,
			LocationSource: domain.LocationSourceUnknown, OriginChannel: "CELLULAR"}, &user); err != nil {
			t.Fatal(err)
		}
	}
	send(ana, "offline-only", "offline-only-token", missed)
	if incident := f.only("offline-only", "offline-only-token"); incident.Description != missed {
		t.Fatalf("unexpected description %q", incident.Description)
	}

	// Through a relay first.
	if _, _, err := f.telemetry.IngestPacket(context.Background(), &domain.TelemetryPacket{IncidentUUID: "relayed-token", PacketUUID: "relayed-token",
		PacketHash: "relayed-token", TargetID: domain.TargetID{Raw: "BLE-BLE-BLE-BLE::relayed-token"}, IncidentType: domain.IncidentTypeMedical,
		Channel: domain.ChannelBLEMesh, DeliveryPath: domain.DeliveryCloudShortcut, Latitude: 13.5, Longitude: 123.5,
		SenderDeviceID: "device-ana", Timestamp: time.Now()}); err != nil {
		t.Fatal(err)
	}
	send(ana, "relayed", "relayed-token", missed)
	if incident := f.only("relayed", "relayed-token"); incident.Description != missed {
		t.Fatalf("unexpected description %q", incident.Description)
	}
}

func TestCheckInTimer_MissedRaisesOneIncident(t *testing.T) {
	f := newCheckInFixture(t)
	if f.call(ana, domain.RoleCitizen, http.MethodGet, "", nil, http.StatusOK).ServerTimer.Running {
		t.Fatal("no worker has run yet")
	}
	recorded := time.Now().Add(-5 * time.Minute).UTC()
	uuid, token := f.arm(ana, fields{"emergency_type": "CRIME", "note": "Jeepney from Daraga", "latitude": 13.1, "longitude": 123.7,
		"gps_accuracy_meters": 12, "location_observed_at": recorded.Format(time.RFC3339)})
	f.run()
	if len(f.incidents(uuid, token)) != 0 {
		t.Fatal("raised before the grace period ended")
	}
	f.expire(uuid)

	// Two workers at once.
	var group sync.WaitGroup
	for range 4 {
		worker := f.worker()
		group.Add(1)
		go func() {
			defer group.Done()
			_, _, _ = worker.RunDue(context.Background())
		}()
	}
	group.Wait()
	f.run()
	incident := f.only(uuid, token)
	if incident.CitizenID == nil || *incident.CitizenID != ana || incident.Latitude != 13.1 || incident.IncidentType != domain.IncidentTypeCrime {
		t.Fatalf("unexpected incident: %+v", incident)
	}
	if !strings.HasPrefix(incident.Description, "Missed check-in.") || !strings.Contains(incident.Description, "Note: Jeepney from Daraga") {
		t.Fatalf("dispatchers cannot see the reason: %q", incident.Description)
	}
	var observed string
	if err := f.db.QueryRow(`SELECT location_observed_at FROM incidents WHERE id = ?`, incident.ID).Scan(&observed); err != nil || !strings.HasPrefix(observed, recorded.Format("2006-01-02T15:04:05")) {
		t.Fatalf("the position's age was lost: %q, %v", observed, err)
	}

	// Late check-in.
	for _, action := range []string{"check-in", "cancel"} {
		late := f.act(ana, http.MethodPost, uuid, action, nil, http.StatusConflict)
		if late.Code != "SOS_ALREADY_RAISED" || late.Timer.Status != "RAISED" || *late.Timer.IncidentID != incident.ID {
			t.Fatalf("unexpected late reply: %+v", late)
		}
	}
	if status := f.only(uuid, token).Status; status != domain.StatusReceived {
		t.Fatalf("a late check-in changed the incident to %s", status)
	}
	// Server first, then the phone.
	if again := f.phoneReport(ana, uuid, token); *again.IncidentID != incident.ID {
		t.Fatal("the phone's copy made another incident")
	}
	f.only(uuid, token)
	if !f.call(ana, domain.RoleCitizen, http.MethodGet, "", nil, http.StatusOK).ServerTimer.Running {
		t.Fatal("the worker ran, so clients should be told")
	}
	f.exec(`UPDATE check_in_worker SET last_run_at = '2026-01-01T00:00:00.000Z'`)
	if f.call(ana, domain.RoleCitizen, http.MethodGet, "", nil, http.StatusOK).ServerTimer.Running {
		t.Fatal("a silent worker must not be reported as running")
	}
}

func TestCheckInTimer_EndedOrExtendedSendsNothing(t *testing.T) {
	f := newCheckInFixture(t)
	for action, status := range map[string]string{"check-in": "CHECKED_IN", "cancel": "CANCELLED"} {
		uuid, token := f.arm(ana, fields{"note": "private", "latitude": 13.1, "longitude": 123.7})
		for range 2 {
			reply := f.act(ana, http.MethodPost, uuid, action, nil, http.StatusOK)
			if reply.Timer.Status != status || reply.Timer.Note != "" || reply.Timer.Latitude != nil {
				t.Fatalf("unexpected %s reply: %+v", action, reply.Timer)
			}
		}
		if code := f.act(ana, http.MethodPut, uuid, "extend", fields{"due_at": after(90)}, http.StatusConflict).Code; code != "TIMER_CLOSED" {
			t.Fatalf("unexpected code %s", code)
		}
		f.expire(uuid)
		f.run()
		if len(f.incidents(uuid, token)) != 0 {
			t.Fatalf("%s still raised an SOS", action)
		}
	}
	uuid, token := f.arm(ana, nil)
	f.expire(uuid)
	f.act(ana, http.MethodPut, uuid, "extend", fields{"due_at": after(120)}, http.StatusOK)
	f.act(ana, http.MethodPut, uuid, "extend", fields{"due_at": after(60)}, http.StatusBadRequest)
	f.run()
	if len(f.incidents(uuid, token)) != 0 {
		t.Fatal("an extended timer raised an SOS")
	}
}

func TestCheckInTimer_LimitsAndOwnership(t *testing.T) {
	f := newCheckInFixture(t)
	f.call(ana, domain.RoleResponder, http.MethodPost, "", f.request(nil), http.StatusForbidden)
	for _, values := range []fields{{"due_at": after(-1)}, {"due_at": after(25 * 60)}, {"due_at": "2026-12-27T21:30"}, {"note": strings.Repeat("x", 501)},
		{"emergency_type": "OTHER"}, {"latitude": 13}, {"latitude": 91, "longitude": 1}, {"report_uuid": ""}, {"transport_token": "ABC"}} {
		f.call(ana, domain.RoleCitizen, http.MethodPost, "", f.request(values), http.StatusBadRequest)
	}
	first := f.request(nil)
	f.call(ana, domain.RoleCitizen, http.MethodPost, "", first, http.StatusCreated)
	f.call(ana, domain.RoleCitizen, http.MethodPost, "", first, http.StatusOK)
	if reply := f.call(ana, domain.RoleCitizen, http.MethodPost, "", f.request(nil), http.StatusConflict); reply.Code != "TIMER_ACTIVE" {
		t.Fatalf("unexpected code %s", reply.Code)
	}
	if reply := f.call(ben, domain.RoleCitizen, http.MethodPost, "", first, http.StatusConflict); reply.Code != "IDS_IN_USE" || reply.Timer != nil {
		t.Fatalf("unexpected reply %+v", reply)
	}

	uuid := first["report_uuid"].(string)
	if f.call(ben, domain.RoleCitizen, http.MethodGet, "", nil, http.StatusOK).Timer != nil {
		t.Fatal("another citizen can see the timer")
	}
	place := func(latitude float64, minutes int) fields {
		return fields{"latitude": latitude, "longitude": 123.7, "location_observed_at": after(minutes)}
	}
	f.act(ben, http.MethodPost, uuid, "check-in", nil, http.StatusNotFound)
	f.act(ben, http.MethodPost, uuid, "cancel", nil, http.StatusNotFound)
	f.act(ben, http.MethodPut, uuid, "extend", fields{"due_at": after(90)}, http.StatusNotFound)
	f.act(ben, http.MethodPut, uuid, "location", place(13, -1), http.StatusNotFound)

	f.act(ana, http.MethodPut, uuid, "location", place(13.2, -1), http.StatusOK)
	if reply := f.act(ana, http.MethodPut, uuid, "location", place(13.3, -3), http.StatusOK); *reply.Timer.Latitude != 13.2 {
		t.Fatal("an older position replaced a newer one")
	}
	f.act(ana, http.MethodPut, uuid, "location", fields{"latitude": 0, "longitude": 0}, http.StatusBadRequest)
}

func TestCheckInTimer_PhoneSentFirst(t *testing.T) {
	f := newCheckInFixture(t)
	uuid, token := f.arm(ana, nil)
	own := f.phoneReport(ana, uuid, token)
	f.expire(uuid)
	f.run()
	if incident := f.only(uuid, token); incident.ID != *own.IncidentID || !strings.HasPrefix(incident.Description, "Missed check-in.") {
		t.Fatalf("unexpected incident: %+v", incident)
	}

	// Through a relay, then a check-in before the server's turn.
	uuid, token = f.arm(ana, nil)
	relayed, _, err := f.telemetry.IngestPacket(context.Background(), &domain.TelemetryPacket{IncidentUUID: token, PacketUUID: token, PacketHash: token,
		TargetID: domain.TargetID{Raw: "BLE-BLE-BLE-BLE::" + token}, IncidentType: domain.IncidentTypeMedical, Channel: domain.ChannelBLEMesh,
		DeliveryPath: domain.DeliveryCloudShortcut, Latitude: 13.5, Longitude: 123.5, SenderDeviceID: "device-ana", Timestamp: time.Now()})
	if err != nil {
		t.Fatal(err)
	}
	reply := f.act(ana, http.MethodPost, uuid, "check-in", nil, http.StatusConflict)
	if reply.Code != "SOS_ALREADY_RAISED" || reply.Timer.IncidentID == nil || *reply.Timer.IncidentID != relayed.ID {
		t.Fatalf("unexpected reply: %+v", reply)
	}
	f.run()
	if incident := f.only(uuid, token); incident.CitizenID == nil || *incident.CitizenID != ana {
		t.Fatalf("the relayed SOS has no owner: %+v", incident)
	}
}

func TestCheckInTimer_NoPositionAndCrashedWorker(t *testing.T) {
	f := newCheckInFixture(t)
	uuid, token := f.arm(ana, fields{"latitude": 0, "longitude": 0})
	f.expire(uuid)
	f.exec(`UPDATE check_in_timers SET status = 'RAISING' WHERE report_uuid = ?`, uuid)
	f.run()
	f.only(uuid, token)
	report, err := f.reports.GetReportByUUID(context.Background(), uuid)
	if err != nil {
		t.Fatal(err)
	}
	if report.Latitude != nil || report.Longitude != nil || report.LocationSource != domain.LocationSourceUnknown ||
		!strings.Contains(*report.Description, "No position was available") {
		t.Fatalf("unexpected report: %+v", report)
	}
}

func TestCheckInTimer_CheckInRacesWorker(t *testing.T) {
	f := newCheckInFixture(t)
	for range 20 {
		uuid, token := f.arm(ana, nil)
		f.expire(uuid)
		done := make(chan struct{})
		go func() {
			defer close(done)
			_, _, _ = f.worker().RunDue(context.Background())
		}()
		_, err := f.timers.End(context.Background(), ana, uuid, domain.CheckInCheckedIn)
		<-done
		f.run()
		want := 0
		if err == domain.ErrCheckInRaised {
			want = 1
		} else if err != nil {
			t.Fatal(err)
		}
		if got := len(f.incidents(uuid, token)); got != want {
			t.Fatalf("check-in said %v, but there are %d incidents", err, got)
		}
	}
}

func TestCheckInTimer_ForeignIDsAndAccountChanges(t *testing.T) {
	f := newCheckInFixture(t)
	uuid, token := f.arm(ana, nil)
	f.phoneReport(ben, uuid, token)
	f.expire(uuid)
	f.run()
	f.run()
	if incident := f.only(uuid+"-check-in", token+"-check-in"); incident.CitizenID == nil || *incident.CitizenID != ana {
		t.Fatalf("the alert was lost: %+v", incident)
	}

	uuid, token = f.arm(ben, nil)
	f.exec(`UPDATE users SET account_status = 'SUSPENDED', is_verified = 0 WHERE id = ?`, ben)
	if err := f.users.DeleteUser(context.Background(), ben); err != domain.ErrUserHasCheckIn {
		t.Fatalf("deleting the account would drop the alert: %v", err)
	}
	f.expire(uuid)
	f.run()
	if incident := f.only(uuid, token); !strings.Contains(incident.Description, "no longer approved") {
		t.Fatalf("unexpected description: %q", incident.Description)
	}
	if err := f.users.DeleteUser(context.Background(), ben); err != nil {
		t.Fatal(err)
	}
	f.only(uuid, token)
}
