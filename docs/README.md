# AGAP Documentation

Central index for protocol specifications, deployment runbooks, feature guides, hardware research, and historical planning snapshots.

For a high-level project overview and repository layout, see the [root README](../README.md).

## Protocols & Sync (`docs/protocols/`)

- [BLE Protocol v2 Specification](protocols/ble-protocol-v2.md) — 21-byte SOS/report frames, 13-byte ACK/STATUS frames, CRC-16/CCITT-FALSE, metadata bits.
- [BLE Protocol v2 Test Vectors](protocols/ble-protocol-v2-test-vectors.json) — shared golden test vectors for Go and Android parity.
- [Data Sync & Gateway Enrichment](protocols/data-sync.md) — minimal uplink and full-detail enrichment pipeline.
- [Location Sources & E7 Encoding](protocols/location-sources.md) — coordinate origins, accuracy byte, and `(0,0)` handling.

## Deployment & Operations (`docs/deployment/`)

- [Hosted Free-Tier Deployment Runbook](deployment/hosted-deployment.md) — primary hosted stack: Cloudflare Pages (web), Cloudflare Workers (gateway), Supabase Postgres (primary API/DB), and optional Netlify + Firebase Firestore standby.
- [CI/CD Pipeline](deployment/ci-cd.md) — GitHub Actions change routing, builds, tests, deploys, and Android APK releases.
- [Self-Hosted Go Backend & API Explorer](deployment/backend-deployment-and-api-explorer.md) — optional self-hosted Go/SQLite deployment, systemd/nginx setup, and embedded `/info` explorer.

## Features (`docs/features/`)

- [Website Incident Chat](features/chat.md) — operational per-incident conversation workflow.
- [Website Map](features/map.md) — admin operational map and shared location resolution.
- [Offline Map Architecture](features/offline-map.md) — OSMDroid packaging and offline tile archives.
- [Check-in Timer](features/check-in-timer.md) — phone and server timer that raises one SOS after a missed check-in.

## Research (`docs/research/`)

- [LoRa + Bluetooth Mesh Feasibility](research/lora-bluetooth-mesh-research.md) — optional long-distance LoRa bridge research (untested prototype scope).
- [LoRa Hardware Procurement (PH)](research/lora-hardware-procurement-ph.md) — Philippine peso listing snapshots and BOM options for LoRa bridge trials.
- [Mesh Encryption](research/mesh-encryption-research.md) — design for signed replies, a locked LoRa link and sealed SOS packets (not built).
- [LoRa Bridge Hardware Plan](../plan/README.md) — staged build plan, 3D board connections, and draft custom PCB schematic (unbuilt).

## Component Documentation

- [Android Docs](../android/docs/README.md) — design system, navigation, offline test accounts, and archived reviews.
- [Android README](../android/README.md) — mobile app setup, `offlineDebug` variant, and Gradle commands.
- [Backend README](../backend/README.md) — Go/SQLite API, route registry, and local `/info` DB explorer.
- [Frontend README](../frontend/README.md) — React Command Center dashboard.
- [Hosted Functions README](../functions/README.md) — shared hosted API handlers and legacy Turso adapter notes.
- [Scripts README](../scripts/README.md) — local dev/stop scripts and Bluetooth log analyzer.
- [Branding Kit](../branding/README.md) · [Remotion Video](../remotion/README.md)

## Archive (`docs/archive/`)

- [Historical Snapshots](archive/README.md) — superseded implementation plans, checklists, and dated optimization reports kept for reference.
