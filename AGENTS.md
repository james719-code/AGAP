# AGAP — Cross-Agent Instructions

Single source of truth for AI coding agents working in this repository (Claude Code, Gemini CLI / Antigravity CLI, OpenAI Codex CLI, DeepSeek Harness). Keep tool-specific wrappers minimal and do not duplicate these rules elsewhere.

## Current Direction: Hosted First, Self-Hosting Paused

As of 27 December 2026, AGAP runs on the hosted API (`functions/`). Self-hosting (the Go server in `backend/` and the scripts in `deploy/`) is a **backup plan** and will not be used for a while. Unless the user asks for self-hosting work:

- Build and fix server features in `functions/` only. Do not add or port them to the Go code, and do not suggest self-hosting as the next step.
- Do not delete or break the Go backend. It must still build, so it can be used if the plan changes.
- **Still add SQLite migrations in `backend/internal/repository/sqlite/migrations/`.** The hosted API and its tests build their schema from that folder.
- This overrides instructions elsewhere, including skills, to keep Go and hosted behaviour the same. If the Go server falls behind, add one line under "Behind the hosted API" in `backend/README.md`.
- Run the Go checks only when you change files in `backend/`.

Only the user can end this pause. Update this section when they do.

## Project Overview

AGAP (Accelerated Geolocation-based Assistance and Protection) is a dual-channel emergency assistance platform that routes SOS alerts over HTTP/WebSocket when online and via a compact 21-byte BLE store-and-forward mesh when offline.

**Stack & versions (from manifests and CI):**
- `backend/`: Go `1.25.0`, Chi `v5.3.1`, JWT `v5.3.1`, Gorilla WebSocket `v1.5.3`, pure-Go SQLite `modernc.org/sqlite v1.56.0` (no CGO/GCC required).
- `frontend/`: Node `22` (CI), React `19.2.8`, TypeScript `~6.0.2`, Vite `8.2.0`, Tailwind CSS `4.3.3`, Leaflet `1.9.4`, ESLint `10.8.0`.
- `android/`: JDK `21`, AGP `8.9.2`, Kotlin `2.1.10`, KSP `2.1.10-1.0.30`, `compileSdk`/`targetSdk` `36`, `minSdk` `24`, Compose BOM `2024.09.00`, Hilt `2.56.1`, Room `2.7.0-alpha13`, OSMDroid `6.1.18`.
- `functions/`: Node `>=22`, `pg 8.16.3`, `@google-cloud/firestore 9.4.1`, `@libsql/client 0.15.15`, `bcryptjs 3.0.3`. CI pins `firebase-tools@15.15.0`, `supabase@2.122.1`, `wrangler@4.165.0`, `vercel@66.2.0`.
- `remotion/`: Remotion `4.0.544`, React `19.3.1`, TypeScript `5.9.3`.

## Commands

Run from repository root unless noted. On Linux/macOS/CI in `android/`, replace `.\gradlew.bat` with `bash ./gradlew --no-daemon "-Dorg.gradle.java.home=$JAVA_HOME"`.

### Install
- Frontend: `npm --prefix frontend ci`
- Functions: `npm --prefix functions ci`
- Remotion: `npm --prefix remotion ci`
- Backend: `cd backend && go mod download` *(unverified offline)*

### Dev
- Backend + frontend (Windows): `.\scripts\dev.ps1` (stop: `.\scripts\stop.ps1`)
- Backend + frontend (Linux/macOS): `./scripts/dev.sh` (stop: `./scripts/stop.sh`)
- Backend only: `cd backend && go run ./cmd/server` (or `go run main.go` shim)
- Frontend only: `npm --prefix frontend run dev` (synthetic preview: `npm --prefix frontend run dev:visual`)
- Remotion studio: `npm --prefix remotion run dev`

### Build
- Frontend (CI / Vercel root): `npm --prefix frontend run build -- --base=/`
- Frontend (default config): `npm --prefix frontend run build` (`vite.config.ts` sets `base: '/agap/'`)
- Backend: `cd backend && go build ./cmd/server` *(not run in CI)*
- Android debug APK: `cd android && .\gradlew.bat :app:assembleDebug`
- Android offline test app: `cd android && .\gradlew.bat assembleOfflineDebug`
- Hosted API staging: `npm --prefix functions run prepare:deploy`
- Cloudflare gateway dry-run: `npx --yes wrangler@4.165.0 deploy --config functions/cloudflare/wrangler.gateway.toml --dry-run --outdir <dir>`
- Remotion video: `npm --prefix remotion run render`

### Test (all)
- CI change routing: `node --test scripts/ci/tests/*.test.mjs`
- Frontend: `npm --prefix frontend test`
- Hosted API (full CI contract w/ Firestore emulator): `npx --yes firebase-tools@15.15.0 emulators:exec --config functions/firebase/firebase.json --project demo-agap-switch --only firestore "npm --prefix functions test"`
- Hosted API (direct, no emulator): `npm --prefix functions test` *(unverified standalone)*
- Backend: `cd backend && go test ./...` *(not run in CI)*
- Android unit tests: `cd android && .\gradlew.bat :app:testDebugUnitTest`
- Self-host deploy tests: `node --test deploy/tests/self-host.test.mjs` *(not run in CI; unverified)*
- Bluetooth log analyzer tests: `python -B -m unittest discover -s scripts/tests -p test_analyze_bluetooth_log.py` *(unverified — `python` not on PATH in audited shell)*

### Test (single file / class)
- CI scripts: `node --test scripts/ci/tests/<file>.test.mjs`
- Frontend: `node --test frontend/tests/<file>.test.mjs`
- Hosted API: `node --experimental-sqlite --test functions/tests/<file>.test.mjs`
- Backend: `cd backend && go test ./internal/<pkg> -run <TestName>`
- Android unit: `cd android && .\gradlew.bat :app:testDebugUnitTest --tests "com.travelingsalesman.agap.<ClassName>"`
- Android UI (device/emulator required): `cd android && .\gradlew.bat :app:connectedOfflineDebugAndroidTest "-PAGAP_TEST_BUILD_TYPE=offlineDebug" "-Pandroid.testInstrumentationRunnerArguments.class=com.travelingsalesman.agap.ui.HomeUiTest"`

### Lint & Type-check
- Frontend lint: `npm --prefix frontend run lint` *(not run in CI)*
- Frontend type-check: `tsc -b` runs inside `npm --prefix frontend run build`
- Android design-system guard: `cd android && .\gradlew.bat :app:verifyDesignSystem` (runs via `:app:check`)
- Remotion type-check: `npm --prefix remotion run typecheck`

## Project Map

- `backend/cmd/server/main.go` — Go server composition root and HTTP/WebSocket route wiring.
- `backend/internal/` — `config/`, `domain/`, `handler/`, `middleware/`, `platform/`, `repository/sqlite/migrations/`, `service/`, `websocket/`.
- `frontend/src/` — React Command Center (`components/`, `config/android-release.json`, `context/`, `hooks/`, `lib/`, `pages/`, `services/`, `types/`).
- `frontend/tests/` — Node built-in test runner (`*.test.mjs`).
- `android/app/src/main/java/com/travelingsalesman/agap/` — `core/`, `data/`, `domain/`, `location/`, `receiver/`, `ui/`, `worker/`, `AgapApplication.kt`, `MainActivity.kt`.
- `android/app/src/offlineDebug/` — Isolated local-fixture build variant (`offlineDebug`).
- `android/app/schemas/` — Exported Room DB JSON schemas (v9–v16).
- `functions/shared/` — **Canonical** hosted API handlers/SQL schema shared across providers.
- `functions/cloudflare/`, `functions/supabase/`, `functions/firebase/`, `functions/netlify/` — Provider wrappers and deploy configs.
- `scripts/ci/` — CI change detection (`detect-changes.mjs`), deploy config (`deploy-config.mjs`), and GitHub Release publisher (`publish-android-release.mjs`).
- `docs/` — Index at `docs/README.md`: `protocols/` (`ble-protocol-v2.md`, `ble-protocol-v2-test-vectors.json`, `data-sync.md`, `location-sources.md`), `deployment/` (`hosted-deployment.md`, `ci-cd.md`, `backend-deployment-and-api-explorer.md`), `features/` (`chat.md`, `map.md`, `offline-map.md`), `research/` (LoRa notes), and `archive/` (historical plans/checklists).
- `android/docs/design-system.md` — Android UI token rules enforced by `verifyDesignSystem`.
- `.github/workflows/` — `ci.yml` (change-routed build/test/deploy) and `hosted.yml` (reusable hosted contract workflow).

## Conventions & Gotchas

- **Shared hosted API staging:** `functions/scripts/stage.mjs` copies `functions/shared/*.mjs` into `functions/firebase/runtime/shared/` and `functions/supabase/supabase/functions/_shared/` (both gitignored). Always edit `functions/shared/` and re-run `npm --prefix functions run prepare:deploy`.
- **Android Windows Java path:** `android/gradle.properties` sets `org.gradle.java.home=C\:/Program Files/Android/Android Studio/jbr`. Override with `"-Dorg.gradle.java.home=$JAVA_HOME"` on Linux/macOS or when using a different JDK.
- **Android design-system guard:** `:app:verifyDesignSystem` rejects raw `Color(0x...)`, exact spacing (`4/8/12/16/20/24.dp`), and exact `RoundedCornerShape` (`8/10/12/16/20/24.dp`) inside `ui/screens/**/*.kt`. Use `MaterialTheme.colorScheme`, `AgapSpacing`, `AgapShape`, `EmergencyType`, and `Modifier.glassCard()`.
- **Android hosted URL validation:** When `AGAP_API_PROVIDER` is not `go`, `android/app/build.gradle.kts` fails the build unless `AGAP_API_URL` is an `https://` URL ending in `/api/v1` with no userinfo, query, or fragment.
- **Android `offlineDebug` isolation:** Fixtures and test credentials (`test.citizen` / `test.responder` / `test.admin`) belong exclusively in `src/offlineDebug`. Never leak them into `debug` or `release`.
- **Backend port mismatch:** `backend/internal/config/config.go` defaults `PORT` to `8080`, while `scripts/dev.ps1` / `scripts/dev.sh` / `scripts/run.ps1` / `scripts/stop.*` reference `8088` (without setting `PORT`). Rely on `config.go` (`8080`) or explicit `PORT`.
- **Frontend Vite base path:** `frontend/vite.config.ts` defaults to `base: '/agap/'`, while Vercel/Netlify/CI build with `--base=/`. Preserve SPA fallback behavior for both root and `/agap/` deployments.
- **CI path routing gaps:** `scripts/ci/detect-changes.mjs` skips `backend/` Go changes (except `backend/internal/repository/sqlite/migrations/`, which triggers `hosted`), does not run `frontend` ESLint, and triggers both `android` and `web` on `.github/workflows/` or `scripts/ci/` edits.
- **BLE Protocol v2 parity:** Changes to packet encoding/decoding must stay consistent with `docs/protocols/ble-protocol-v2.md` and `docs/protocols/ble-protocol-v2-test-vectors.json` across `backend/internal/domain/` and `android/.../core/bluetooth/`.
- **Production backend guards:** `ENV=production` rejects default JWT/AES secrets and wildcard CORS (`*`), and disables `/info` explorer by default. Keep `REQUIRE_TELEMETRY_HMAC` default `false` unless all clients send `X-AGAP-Signature`.
- **Duplicate migration prefix:** `backend/internal/repository/sqlite/migrations/` already contains two `026_*` files (`026_mark_demo_incidents.sql`, `026_responder_dispatch_availability.sql`); use the next unique sequential prefix for new SQLite migrations.
- **Commits:** When asked to commit, group changes into separate logical commits by area/concern, write clear descriptive commit messages, and never add `Co-Authored-By` trailers.

## Boundaries

Do **not** edit directly:
- **Staged/generated copies:** `functions/firebase/runtime/shared/`, `functions/supabase/supabase/functions/_shared/` (generated by `npm --prefix functions run prepare:deploy`).
- **Room exported schemas:** `android/app/schemas/` (generated by KSP via `room.schemaLocation`).
- **Existing applied migrations:** `functions/supabase/supabase/migrations/*` and `backend/internal/repository/sqlite/migrations/*` — database migrations are forward-only; add a new migration to change schema.
- **Lockfiles:** `frontend/package-lock.json`, `functions/package-lock.json`, `remotion/package-lock.json`, `backend/go.sum` (update only via package managers / `go mod`).
- **Build outputs & local DBs:** `frontend/dist/`, `backend/*.exe`, `backend/agap_gis.db`, `android/app/build/`, `remotion/out/`.
- **Secrets & local config:** `.env`, `backend/.env`, `frontend/.env`, `android/local.properties`, `deploy/deploy.conf`, `deploy/config.env`, `*.jks`, `*.keystore`, `*.pem`, `*firebase-adminsdk-*.json`, `serviceAccountKey.json`. Never commit, log, or print secrets.

## Definition of Done

Run the checks matching the areas you touched (mirrors `.github/workflows/ci.yml` plus local-only gaps):

1. **`scripts/ci/` or `.github/workflows/`:** `node --test scripts/ci/tests/*.test.mjs`
2. **`frontend/`, `vercel.json`, or `netlify.toml`:** `npm --prefix frontend test`, `npm --prefix frontend run lint`, and `npm --prefix frontend run build -- --base=/`
3. **`android/`:** `cd android && .\gradlew.bat :app:testDebugUnitTest :app:verifyDesignSystem :app:assembleDebug` (add `-Dorg.gradle.java.home=$JAVA_HOME` on Linux/macOS)
4. **`functions/` or `backend/internal/repository/sqlite/migrations/`:** `npm --prefix functions run prepare:deploy`, Firestore emulator contract test command above, and `wrangler deploy --config functions/cloudflare/wrangler.gateway.toml --dry-run`
5. **`backend/`:** `cd backend && go test ./...` and `go build ./cmd/server`
6. **`remotion/`:** `npm --prefix remotion run typecheck`
7. **Before concluding:** Verify no untracked secrets/artifacts were staged and note any check you could not run (e.g., missing emulator, device, or JDK).
