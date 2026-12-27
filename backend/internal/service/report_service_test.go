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

func TestReportService_AcceptsSOSWithoutLocation(t *testing.T) {
	db, err := sqlite.Open(filepath.Join(t.TempDir(), "no_location.db"))
	if err != nil {
		t.Fatalf("open DB: %v", err)
	}
	defer db.Close()
	hub := websocket.NewHub()
	go hub.Run()
	telemetrySvc := service.NewTelemetryService(sqlite.NewTelemetryRepo(db), nil, nil, cache.NewTTLCache(time.Minute), hub)
	reportSvc := service.NewReportService(sqlite.NewReportRepository(db), sqlite.NewAgencyRepo(db), telemetrySvc)
	ctx := context.Background()

	report, err := reportSvc.CreateOrEnrichReport(ctx, &domain.CreateReportRequest{
		ReportUUID: "no-location", TransportToken: "a73c91f2084d", ReporterDeviceID: "device-a",
		SubmissionType: "QUICK_SOS", SubjectRelation: "SELF", EmergencyType: "FIRE",
		LocationSource: domain.LocationSourceUnknown, OriginChannel: "CELLULAR",
	}, nil)
	if err != nil {
		t.Fatalf("SOS without a location must be accepted: %v", err)
	}
	if report.IncidentID == nil || report.Latitude != nil || report.LocationSource != domain.LocationSourceUnknown {
		t.Fatalf("unexpected report: %+v", report)
	}

	if err := telemetrySvc.UpdateIncidentLocation(ctx, *report.IncidentID, 13.4, 123.4, 8); err != nil {
		t.Fatalf("later position: %v", err)
	}
	incident, err := sqlite.NewTelemetryRepo(db).GetIncidentByID(ctx, *report.IncidentID)
	if err != nil || incident.Latitude != 13.4 {
		t.Fatalf("later position was not stored: %+v, %v", incident, err)
	}
}

func TestReportService_CreateAndEnrichReport(t *testing.T) {
	tmpDir := t.TempDir()
	dbPath := filepath.Join(tmpDir, "test_report_service.db")

	db, err := sqlite.Open(dbPath)
	if err != nil {
		t.Fatalf("failed to open sqlite DB: %v", err)
	}
	defer db.Close()

	reportRepo := sqlite.NewReportRepository(db)
	agencyRepo := sqlite.NewAgencyRepo(db)
	telemetryRepo := sqlite.NewTelemetryRepo(db)
	telemetrySvc := service.NewTelemetryService(telemetryRepo, nil, nil, cache.NewTTLCache(time.Minute), websocket.NewHub())
	reportSvc := service.NewReportService(reportRepo, agencyRepo, telemetrySvc)

	ctx := context.Background()

	// Seed test user to satisfy foreign key constraint on reporter_user_id
	_, err = db.ExecContext(ctx, `
		INSERT INTO users (id, username, password_hash, role, account_status, name, phone_number)
		VALUES (42, 'testreporter', 'hash', 'CITIZEN', 'APPROVED', 'Test Reporter', '09123456789')
	`)
	if err != nil {
		t.Fatalf("failed to seed test user: %v", err)
	}

	userID := int64(42)

	lat := 13.1391
	lon := 123.7438
	acc := 15.0

	// 1. Create initial minimal gateway report
	req := &domain.CreateReportRequest{
		ReportUUID:           "rep-uuid-001",
		TransportToken:       "ABCDEF",
		GatewayDeviceID:      "gateway-dev-01",
		SubmissionType:       "QUICK_SOS",
		SubjectRelation:      "SELF",
		EmergencyType:        "MEDICAL",
		LocationSource:       "GPS",
		SelectedBarangayCode: "PH-ALB-LEG-001",
		Latitude:             &lat,
		Longitude:            &lon,
		GPSAccuracyMeters:    &acc,
		OriginChannel:        "BLE_MESH",
	}

	created, err := reportSvc.CreateOrEnrichReport(ctx, req, &userID)
	if err != nil {
		t.Fatalf("unexpected error creating report: %v", err)
	}
	if created == nil || created.TransportToken != "ABCDEF" {
		t.Fatalf("expected created report with transport token ABCDEF, got %+v", created)
	}
	if created.DetailState != "MINIMAL" {
		t.Fatalf("expected MINIMAL detail state for gateway report without description, got %s", created.DetailState)
	}

	// 2. Enrich report with full detailed information
	enrichReq := &domain.CreateReportRequest{
		ReportUUID:           "rep-uuid-001",
		TransportToken:       "ABCDEF",
		GatewayDeviceID:      "gateway-dev-01",
		SubmissionType:       "DETAILED",
		SubjectRelation:      "FAMILY_MEMBER",
		EmergencyType:        "MEDICAL",
		Subtype:              "CARDIAC_ARREST",
		Description:          "Patient experiencing chest pain and shortness of breath.",
		PeopleAffected:       1,
		ImmediateDanger:      true,
		LocationSource:       "GPS",
		SelectedBarangayCode: "PH-ALB-LEG-001",
		Latitude:             &lat,
		Longitude:            &lon,
		GPSAccuracyMeters:    &acc,
		OriginChannel:        "CELLULAR",
	}

	enriched, err := reportSvc.CreateOrEnrichReport(ctx, enrichReq, &userID)
	if err != nil {
		t.Fatalf("unexpected error enriching report: %v", err)
	}
	if enriched.DetailState != "FULL" {
		t.Fatalf("expected FULL detail state after enrichment, got %s", enriched.DetailState)
	}
	if enriched.Description == nil || *enriched.Description != "Patient experiencing chest pain and shortness of breath." {
		t.Fatalf("unexpected description: %v", enriched.Description)
	}

	// A second citizen cannot claim the first citizen's idempotency key.
	_, err = db.ExecContext(ctx, `
		INSERT INTO users (id, username, password_hash, role, account_status, name, phone_number)
		VALUES (43, 'otherreporter', 'hash', 'CITIZEN', 'APPROVED', 'Other Reporter', '09999999999')
	`)
	if err != nil {
		t.Fatalf("failed to seed second test user: %v", err)
	}
	otherUserID := int64(43)
	if _, err := reportSvc.CreateOrEnrichReport(ctx, enrichReq, &otherUserID); err != domain.ErrUnauthorized {
		t.Fatalf("expected cross-user report enrichment to be rejected, got %v", err)
	}

	// 3. Query user reports
	userReports, err := reportSvc.GetUserReports(ctx, userID)
	if err != nil {
		t.Fatalf("failed to fetch user reports: %v", err)
	}
	if len(userReports) == 0 {
		t.Fatalf("expected at least 1 user report, got 0")
	}

	// 4. Query incident reports
	if enriched.IncidentID != nil {
		_, err = db.ExecContext(ctx, `
			INSERT INTO incident_reports (
				report_uuid, transport_token, incident_id, emergency_type,
				reporter_device_id, gateway_device_id, description,
				people_affected, selected_barangay_code
			) VALUES (?, ?, ?, ?, NULL, NULL, NULL, NULL, NULL)
		`, "rep-uuid-null-device", "NULLDEVICE", *enriched.IncidentID, "MEDICAL")
		if err != nil {
			t.Fatalf("failed to seed nullable report: %v", err)
		}

		incReports, err := reportSvc.GetIncidentReports(ctx, *enriched.IncidentID)
		if err != nil {
			t.Fatalf("failed to fetch incident reports: %v", err)
		}
		if len(incReports) != 2 {
			t.Fatalf("expected 2 reports for incident ID %d, got %d", *enriched.IncidentID, len(incReports))
		}
		var populated, nullable *domain.IncidentReport
		for _, report := range incReports {
			if report.ReportUUID == "rep-uuid-001" {
				populated = report
			}
			if report.ReportUUID == "rep-uuid-null-device" {
				nullable = report
			}
		}
		if populated == nil || populated.GatewayDeviceID == nil || *populated.GatewayDeviceID != "gateway-dev-01" {
			t.Fatalf("expected populated gateway device ID, got %+v", populated)
		}
		if nullable == nil || nullable.ReporterDeviceID != nil || nullable.GatewayDeviceID != nil ||
			nullable.Description != nil || nullable.PeopleAffected != nil || nullable.SelectedBarangayCode != nil {
			t.Fatalf("expected nullable database fields to remain nil, got %+v", nullable)
		}
	}
}
