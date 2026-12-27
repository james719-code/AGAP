package repository

import (
	"context"
	"time"

	"github.com/travelingsalesman/agap/backend/internal/domain"
)

type IncidentFilter struct {
	IncidentType string
	Status       string
	RegionCode   string
	CitizenID    *int64
	Since        *time.Time
	Limit        int
	Offset       int
	ExcludeDemo  bool
	ClosedOnly   bool
}

type TelemetryRepository interface {
	SaveIncident(ctx context.Context, packet *domain.TelemetryPacket) (*domain.Incident, bool, error)
	RecordMeshDeliveryEvent(ctx context.Context, event *domain.MeshDeliveryEvent) error
	GetIncidentByID(ctx context.Context, id int64) (*domain.Incident, error)
	GetIncidentByIncidentUUID(ctx context.Context, incidentUUID string) (*domain.Incident, error)
	GetIncidentByPacketUUID(ctx context.Context, packetUUID string) (*domain.Incident, error)
	GetIncidentByPacketHash(ctx context.Context, packetHash string) (*domain.Incident, error)
	ListIncidents(ctx context.Context, filter IncidentFilter) ([]*domain.Incident, int, error)
	CanCitizenAccessIncident(ctx context.Context, incidentID, userID int64) (bool, error)
	UpdateIncidentStatus(ctx context.Context, incidentID int64, status domain.IncidentStatus) error
	UpdateIncidentLocation(ctx context.Context, incidentID int64, lat, lng, accuracyMeters float64) error
	// ApplyRelayedLocation moves an open incident to a mesh packet's position when the packet
	// comes from the device that raised it and is newer. It reports whether the incident moved.
	ApplyRelayedLocation(ctx context.Context, incidentID int64, packet *domain.TelemetryPacket) (bool, error)

	AppendIncidentStatusHistory(ctx context.Context, event *domain.IncidentStatusHistory) error
	ListIncidentStatusHistory(ctx context.Context, incidentID int64) ([]*domain.IncidentStatusHistory, error)
	ListIncidentStatusHistoryBulk(ctx context.Context, incidentIDs []int64) (map[int64][]*domain.IncidentStatusHistory, error)
	Ping(ctx context.Context) error
	Close() error
}
