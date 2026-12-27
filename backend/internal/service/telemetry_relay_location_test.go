package service_test

import (
	"context"
	"path/filepath"
	"testing"
	"time"

	"github.com/travelingsalesman/agap/backend/internal/domain"
	"github.com/travelingsalesman/agap/backend/internal/platform/cache"
	"github.com/travelingsalesman/agap/backend/internal/repository/sqlite"
	"github.com/travelingsalesman/agap/backend/internal/service"
	"github.com/travelingsalesman/agap/backend/internal/websocket"
)

func TestTelemetryService_RelayedSOSMovesIncident(t *testing.T) {
	for name, dedupTTL := range map[string]time.Duration{"cached": time.Minute, "after restart": time.Nanosecond} {
		t.Run(name, func(t *testing.T) {
			db, err := sqlite.Open(filepath.Join(t.TempDir(), "relay.db"))
			if err != nil {
				t.Fatalf("open DB: %v", err)
			}
			defer db.Close()
			hub := websocket.NewHub()
			go hub.Run()
			svc := service.NewTelemetryService(sqlite.NewTelemetryRepo(db), nil, nil, cache.NewTTLCache(dedupTTL), hub)
			ctx := context.Background()
			target, _ := domain.ParseTargetID("BLE-BLE-BLE-BLE::a73c91f2084d")
			raised := time.Now().UTC().Add(-30 * time.Minute).Truncate(time.Minute)

			send := func(lat float64, positionTime time.Time, device string) *domain.Incident {
				t.Helper()
				incident, _, err := svc.IngestPacket(ctx, &domain.TelemetryPacket{
					IncidentUUID: "a73c91f2084d", PacketUUID: "a73c91f2084d", PacketHash: "a73c91f2084d",
					TargetID: target, IncidentType: domain.IncidentTypeMedical, Channel: domain.ChannelBLEMesh,
					DeliveryPath: domain.DeliveryCloudShortcut, Latitude: lat, Longitude: 123.74, GPSAccuracy: 12,
					SenderDeviceID: device, Timestamp: raised, LocationObservedAt: positionTime,
				})
				if err != nil {
					t.Fatalf("ingest: %v", err)
				}
				return incident
			}
			expect := func(reason string, incident *domain.Incident, lat float64) {
				t.Helper()
				if incident.Latitude != lat {
					t.Fatalf("%s: latitude %v, want %v", reason, incident.Latitude, lat)
				}
			}

			first := send(13.10, raised, "device-a")
			moved := send(13.20, raised.Add(10*time.Minute), "device-a")
			expect("newer position", moved, 13.20)
			if moved.ID != first.ID || !moved.EventTimestamp.Equal(first.EventTimestamp) {
				t.Fatalf("update must keep the incident and its SOS time: %+v", moved)
			}
			expect("late older position", send(13.15, raised.Add(5*time.Minute), "device-a"), 13.20)
			expect("other device", send(13.30, raised.Add(12*time.Minute), "device-b"), 13.20)
			expect("anonymous packet", send(13.30, raised.Add(12*time.Minute), ""), 13.20)
			expect("older gateway without a position time", send(13.30, time.Time{}, "device-a"), 13.20)
			expect("far future time", send(13.30, time.Now().Add(time.Hour), "device-a"), 13.20)

			if err := svc.UpdateIncidentLocation(ctx, first.ID, 13.40, 123.74, 5); err != nil {
				t.Fatalf("online update: %v", err)
			}
			expect("mesh position older than an online one", send(13.30, raised.Add(20*time.Minute), "device-a"), 13.40)

			if err := svc.UpdateStatus(ctx, first.ID, domain.StatusCancelled, nil, ""); err != nil {
				t.Fatalf("close incident: %v", err)
			}
			expect("closed incident", send(13.50, time.Now().Add(time.Minute), "device-a"), 13.40)
		})
	}
}
