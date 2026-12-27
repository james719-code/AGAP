---
name: ble-protocol-change
description: Update AGAP BLE Mesh Protocol v2 encoding, decoding, routing, or packet fields in lockstep across Go backend, Android Bluetooth code, spec docs, and shared test vectors. Use when changing 21-byte SOS/report frames, 13-byte ACK/STATUS frames, CRC-16, E7 coordinates, header/metadata bits, or BLE relay packet handling.
---

# Change BLE Protocol v2

Keep the wire format identical across the Go backend, Android client, specification, and test vectors.

## 1. Check the Canonical Spec & Vectors First

Read before editing any codec:
- `docs/protocols/ble-protocol-v2.md` — byte/bit layout (21-byte emergency packets, 13-byte ACK/STATUS packets, CRC-16/CCITT-FALSE, E7 coordinates, location sources, accuracy byte).
- `docs/protocols/ble-protocol-v2-test-vectors.json` — shared golden test vectors.

Note: BLE v2 transport packets use CRC-16/CCITT-FALSE for corruption detection only; **do not claim over-the-air BLE encryption** in docs or comments.

## 2. Update Both Implementations Together

Self-hosting is paused (see `AGENTS.md`), but the Go codec shares these test vectors. Update it only when the wire format changes, not for relay or queue behaviour.

- **Go backend (`backend/internal/domain/`):**
  - `ble_codec.go` and `ble_codec_test.go`
  - `compact_telemetry.go` and `compact_telemetry_test.go`
  - `target_id.go` and `target_id_test.go` (if target ID encoding changes)
- **Android (`android/app/src/main/java/com/travelingsalesman/agap/core/bluetooth/`):**
  - `BleMeshPacketCodec.kt`, `BlePeerBeaconCodec.kt`, `NearbyMeshFrameCodec.kt`, `BlePacketProcessor.kt`, `BleMeshManager.kt`, `BleRelayScheduler.kt`, `BleVisibilityPolicy.kt`, `MeshHex.kt` (whichever are affected)
  - Corresponding tests under `android/app/src/test/java/com/travelingsalesman/agap/core/bluetooth/`
- **Docs & vectors:** Update `docs/protocols/ble-protocol-v2.md` and `docs/protocols/ble-protocol-v2-test-vectors.json` when any byte/bit definition or expected encoding changes.
- Keep `src/offlineDebug` free of real BLE transmission changes (that variant disables Bluetooth permissions by design).

## 3. Verify

1. **Go codec & telemetry tests:**
   ```sh
   cd backend && go test ./internal/domain ./internal/handler ./internal/service
   ```
2. **Android BLE unit tests:**
   ```powershell
   cd android
   .\gradlew.bat :app:testDebugUnitTest --tests "com.travelingsalesman.agap.core.bluetooth.*"
   ```
   (Linux/macOS: `bash ./gradlew --no-daemon "-Dorg.gradle.java.home=$JAVA_HOME" ...`)
3. **BLE log analyzer (if log formats/events changed):**
   ```sh
   python -B -m unittest discover -s scripts/tests -p test_analyze_bluetooth_log.py
   ```
   (Mark unverified if `python` is unavailable in the environment.)
4. Physical two-phone BLE advertising/relay behavior cannot be verified on emulators or unit tests — note that clearly in your summary.
