# AGAP: Accelerated Geolocation-based Assistance and Protection

> **Help is within reach.** AGAP is a community-powered emergency assistance platform that routes SOS alerts over standard mobile networks when online, and across a compact 21-byte Bluetooth Low Energy (BLE) store-and-forward mesh when internet access is unavailable.

**Media & identity:** [AGAP brand kit](branding/) · [Music-only visual explainer (Remotion)](remotion/)

---

## The Fellowship

- **James Ryan Sentelices Gallego** (Team Leader)
- **Diomar Balasta Molina** (Team Member)
- **Jay Virgil Alto Romero** (Team Member)
- **Gil IV Miguel Salvador I. Cea** (Team Member)

---

## Problem Context & Dual-Channel Architecture

In emergencies—late-night crimes, acute medical crises, traffic collisions, or typhoon blackouts in Legazpi City—traditional channels fail due to:

1. **Connectivity Dead Spots** — remote areas, concrete structures, or mountainous terrain lacking cellular coverage.
2. **Mobile Load Depletion** — citizens unable to place voice calls or send SMS with zero prepaid load.
3. **Infrastructure Collapse** — power outages or fiber cuts taking down local cell towers.

AGAP handles this with two communication lanes and two supported backend deployment modes:

- **Primary Lane (Online Mode):** Direct HTTP/WebSocket reporting over cellular data or Wi-Fi.
- **Fallback Lane (Offline Mode):** Compact 21-byte BLE Protocol v2 distress frames (binary E7 coordinates, emergency classification, location source, CRC-16) hop phone-to-phone with TTL expiration, hop caps, and persistent deduplication until reaching a responder or internet gateway.
- **Primary Hosted Backend:** **Cloudflare Pages** serves the React Command Center, **Cloudflare Workers** provides the public API gateway, and **Supabase Postgres** runs the primary API and database (with an optional **Netlify + Firebase Firestore** standby). See [Hosted Deployment Runbook](docs/deployment/hosted-deployment.md).
- **Optional Self-Hosted Backend:** A standalone **Go + SQLite** server (`backend/`) with WebSocket live updates and an embedded dev-only `/info` API & DB explorer. See [Backend README](backend/README.md) and [Self-Hosted Deployment Guide](docs/deployment/backend-deployment-and-api-explorer.md).

---

## Repository Layout

| Path | Description |
| :--- | :--- |
| `android/` | Kotlin + Jetpack Compose mobile app (`CITIZEN`, `RESPONDER`, `ADMIN`), BLE v2 mesh, Room offline DB, OSMDroid map. See [android/README.md](android/README.md). |
| `frontend/` | React 19 + TypeScript + Vite Command Center dashboard (Leaflet map, incidents, dispatch, chat, admin). See [frontend/README.md](frontend/README.md). |
| `functions/` | Canonical hosted API handlers (`functions/shared/`) with wrappers for Cloudflare, Supabase, Firebase, and Netlify. See [functions/README.md](functions/README.md). |
| `backend/` | Optional self-hosted Go 1.25 + Chi + pure-Go SQLite API server and WebSocket hub. See [backend/README.md](backend/README.md). |
| `docs/` | Organized protocol specs, deployment runbooks, feature guides, research, and archive. See [docs/README.md](docs/README.md). |
| `scripts/` | Local dev/stop scripts, CI change-routing/release scripts, and BLE log analyzer. See [scripts/README.md](scripts/README.md). |
| `deploy/` | Optional self-hosted systemd, nginx, and deployment helper configs. |
| `branding/` | Logos, illustrations, and visual identity assets. See [branding/README.md](branding/README.md). |
| `remotion/` | Remotion promo/explainer video compositions. See [remotion/README.md](remotion/README.md). |

---

## Core Platform Features

### 1. Compact 21-Byte BLE Mesh Protocol v2
- **Upward Distress SOS (Type `00` & `01`):** 21-byte advertising frame containing Header, Metadata (Subject, Hop Count, Location Source), 6-byte Transport Token, signed Int32 Lat/Lon E7 coordinates, Accuracy Byte, Creation Time Slot, and CRC-16 checksum.
- **Downward ACK & Status (Type `10` & `11`):** 13-byte coded status updates (`SOS_RECEIVED`, `HELP_EN_ROUTE`, `RESOLVED`, etc.) with CRC-16 checking.
- **Offline Predefined Messages:** Pre-populated catalog resolves numeric codes to localized text without network access.

### 2. Normalized Data Model & Geographic Hierarchy
- Unified `users` with `user_devices` and `user_emergency_contacts`.
- Normalized Albay PSGC hierarchy: `provinces` → `municipalities` → `barangays` → `addresses`.
- `rescue_units` linked to agencies and responders (`AMBULANCE`, `FIRE_TRUCK`, `PATROL_CAR`, `RESCUE_BOAT`, `FOOT_PATROL`).

### 3. Admin Account Verification Gateway
- Newly registered `CITIZEN` and `RESPONDER` accounts start unverified (`is_verified = 0`) and cannot sign in until an `ADMIN` approves them.

### 4. Consolidated 3-Role Architecture
- **`CITIZEN`:** Triggers SOS, views personal sent telemetry, manages emergency contacts.
- **`RESPONDER`:** Receives live telemetry, views GIS map, dispatches rescue units, broadcasts downward acknowledgments.
- **`ADMIN`:** Full system administration, incident oversight, and user account verification.

### 5. Time-Bounded Mesh Relaying & Privacy
- Strict TTL expiration (2-hour SOS TTL, 1-hour ACK/STATUS TTL), max 15-hop limit, and persistent deduplication.
- Silent background relaying forwards packets without exposing victim PII or displaying another citizen's emergency UI.
- Terminal states (`RESOLVED` / `CANCELLED`) propagate tombstones to suppress stale relays.

---

## Architecture Diagrams

### Database Entity-Relationship (ER) Diagram

```mermaid
erDiagram
    USERS ||--o{ USER_DEVICES : "owns"
    USERS ||--o{ USER_EMERGENCY_CONTACTS : "has"
    USERS ||--o{ REPORTS : "files / handles"

    PROVINCES ||--o{ MUNICIPALITIES : "contains"
    MUNICIPALITIES ||--o{ BARANGAYS : "contains"
    BARANGAYS ||--o{ ADDRESSES : "locates"

    ADDRESSES ||--o{ REPORTS : "location of"
    ACCIDENT_TYPES ||--o{ REPORTS : "categorizes"
    AGENCIES ||--o{ RESPONDER_UNITS : "manages"
    RESPONDER_UNITS ||--o{ REPORTS : "dispatched to"

    USERS {
        int id PK
        string role "CITIZEN | RESPONDER | ADMIN"
        string username
        string password_hash
        string name
        string birthday
        string gender
        string phone_number
        string email
        string medical_info
        string national_id
        boolean is_verified "Pending Admin Approval"
    }

    USER_DEVICES {
        int id PK
        int user_id FK
        string device_hardware_id
    }

    USER_EMERGENCY_CONTACTS {
        int id PK
        int user_id FK
        string contact_name
        string phone_number
        string relationship
    }

    ADDRESSES {
        int id PK
        int barangay_id FK
        string street_address
        double latitude
        double longitude
    }

    ACCIDENT_TYPES {
        int id PK
        string codename "MEDICAL | ACCIDENT | FIRE | DISASTER | CRIME"
        string name
        string possible_messages_description
    }

    PREDEFINED_MESSAGES {
        int id PK
        string code "e.g. HELP_EN_ROUTE, RESCUE_DISPATCHED"
        string message_text
    }

    REPORTS {
        int id PK
        string packet_id
        int citizen_id FK
        int responder_id FK
        int accident_type_id FK
        int address_id FK
        double latitude
        double longitude
        boolean false_positive
        string status "ACTIVE | DISPATCHED | RESOLVED"
    }
```

### Compact BLE Mesh Frame (v2)

```mermaid
packet-beta
0-7: "Byte 0: Ver (01) | Type (2b) | Category (3b) | Danger (1b)"
8-15: "Byte 1: Subject (2b) | Hops (4b) | LocSource (2b)"
16-63: "Bytes 2-7: Transport Token (6 Bytes / 48-bit random)"
64-95: "Bytes 8-11: Latitude E7 (Int32 Big-Endian)"
96-127: "Bytes 12-15: Longitude E7 (Int32 Big-Endian)"
128-135: "Byte 16: Accuracy Meters (0-254 or 255)"
136-151: "Bytes 17-18: Creation Slot (Uint16)"
152-167: "Bytes 19-20: CRC-16 CCITT-FALSE (Uint16)"
```

### User Account Verification Sequence

```mermaid
sequenceDiagram
    autonumber
    actor User as Citizen / Responder User
    actor Admin as Admin Operator
    participant API as AGAP API (Hosted / Go)
    participant DB as Database (Postgres / SQLite)

    User->>API: POST /api/v1/auth/register
    API->>DB: INSERT INTO users (is_verified = 0)
    API-->>User: 201 Created (Pending Verification)

    User->>API: POST /api/v1/auth/login
    API-->>User: 403 Forbidden (pending admin verification)

    Admin->>API: PUT /api/v1/admin/users/verify
    API->>DB: UPDATE users SET is_verified = 1
    API-->>Admin: 200 OK

    User->>API: POST /api/v1/auth/login
    API-->>User: 200 OK + Session / JWT Token
```

---

## Documentation

Browse the full documentation index at [docs/README.md](docs/README.md).

- **Protocols & Sync:** [BLE Protocol v2](docs/protocols/ble-protocol-v2.md) · [Test Vectors](docs/protocols/ble-protocol-v2-test-vectors.json) · [Data Sync](docs/protocols/data-sync.md) · [Location Sources](docs/protocols/location-sources.md)
- **Deployment & CI/CD:** [Hosted Deployment Runbook](docs/deployment/hosted-deployment.md) · [CI/CD Pipeline](docs/deployment/ci-cd.md) · [Self-Hosted Go Backend](docs/deployment/backend-deployment-and-api-explorer.md)
- **Features:** [Offline Map](docs/features/offline-map.md) · [Website Map](docs/features/map.md) · [Incident Chat](docs/features/chat.md)
- **Research:** [LoRa + BLE Mesh Feasibility](docs/research/lora-bluetooth-mesh-research.md) · [LoRa Procurement (PH)](docs/research/lora-hardware-procurement-ph.md)
- **Android:** [Design System](android/docs/design-system.md) · [Navigation](android/docs/navigation.md) · [Offline Test Accounts](android/docs/offline-test-accounts.md)
- **Archive:** [Historical Plans & Checklists](docs/archive/README.md)

---

## Developer Setup & Quick Start

GitHub Actions tests and publishes Android APKs and selectively deploys Supabase and Cloudflare. See [docs/deployment/ci-cd.md](docs/deployment/ci-cd.md) and [docs/deployment/hosted-deployment.md](docs/deployment/hosted-deployment.md) for hosted setup.

### Prerequisites

- **Node.js:** `22` (matches CI for `frontend/`, `functions/`, `remotion/`)
- **Go:** `1.25.0` (only needed for the optional self-hosted `backend/`)
- **Android Studio / JDK:** `JDK 21` (`compileSdk`/`targetSdk` `36`, `minSdk` `24`)

### Local Launch (Optional Go Backend + Web Dashboard)

**PowerShell (Windows):**
```powershell
.\scripts\dev.ps1   # Start backend + frontend
.\scripts\stop.ps1  # Stop running backend + frontend
```

**Bash (Linux / macOS):**
```bash
chmod +x scripts/dev.sh scripts/stop.sh
./scripts/dev.sh    # Start backend + frontend
./scripts/stop.sh   # Stop running backend + frontend
```

### Environment Configuration

Copy the example files before running locally:

```bash
cp .env.example .env
cp frontend/.env.example frontend/.env
cp android/.env.example android/local.properties
```

Key variables:

| Variable | Description |
| :--- | :--- |
| `VITE_API_BASE_URL` | API base URL (e.g. `http://localhost:8080/api/v1` or hosted Cloudflare Worker URL) |
| `VITE_WS_URL` | WebSocket URL for Go backend (e.g. `ws://localhost:8080/ws`) |
| `AGAP_API_PROVIDER` | Android API provider (`go`, `cloudflare`, `supabase`, or `firebase`) |
| `AGAP_API_URL` | Android HTTPS API base URL ending in `/api/v1` |
| `JWT_SECRET` | Go backend JWT signing secret (keep private) |
| `PORT` | Go backend HTTP port (default: `8080` in `backend/internal/config/config.go`; note `scripts/` reference `8088` unless `PORT` is set) |

For the complete Go API route registry, seed credentials, and embedded dev-only `/info` Database & API Explorer, see [backend/README.md](backend/README.md).

---

## License & Acknowledgments

**Copyright © 2026 The Fellowship (Traveling Salesman) and AGAP contributors. All rights reserved.**

This repository is public for viewing, but AGAP is **not open source**. You need written permission from the copyright holders to copy, modify, distribute or use its code and assets, except where GitHub's terms or applicable law already allow it. See [LICENSE](LICENSE) for the full terms.

Third-party libraries, fonts and map data keep their own licences. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, available under the ODbL.

AGAP does not replace official emergency services, and alert delivery is not guaranteed.

Developed by **The Fellowship (Traveling Salesman)**. AGAP is an independent emergency assistance project dedicated to ensuring no cry for help goes unheard.
