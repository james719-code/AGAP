---
name: add-db-migration
description: Add forward-only database migrations safely across AGAP's Go SQLite backend, hosted Postgres/Supabase schema, and Android Room database. Use when adding/altering tables, columns, indexes, or constraints in backend SQLite migrations, functions/shared/hosted-schema.sql, Supabase migrations, or Android Room entities.
---

# Add a Database Migration

All AGAP migrations are **forward-only**. Never edit an already applied migration file or generated Room schema JSON.

## 1. Shared SQLite (`backend/internal/repository/sqlite/migrations/`)

Still required while self-hosting is paused (see `AGENTS.md`): the hosted API builds its schema from this folder. The Go code itself does not need to use the new schema.

1. List existing files first. The directory has a **duplicate `026_*` prefix** (`026_mark_demo_incidents.sql`, `026_responder_dispatch_availability.sql`); pick the next unused sequential 3-digit prefix (currently `039_<snake_case>.sql`).
2. `backend/internal/repository/sqlite/db.go` embeds `migrations/*.sql` and tracks applied filenames in `schema_migrations`.
3. `functions/scripts/sqlite.mjs` applies the same SQLite migrations sorted lexicographically before applying `functions/shared/hosted-schema.sql`. If your migration rebuilds a table with `PRAGMA foreign_keys = OFF`, keep that pragma explicit so `sqlite.mjs` detects it and toggles foreign keys around the transaction.
4. Note: `scripts/ci/detect-changes.mjs` routes any change under `backend/internal/repository/sqlite/migrations/` to the `hosted` CI job.

## 2. Hosted API & Supabase Postgres (`functions/`)

- **Hosted-only tables** (sessions, login attempts): update `functions/shared/hosted-schema.sql` (uses SQLite-compatible DDL).
- **Supabase Postgres schema changes**: add a **new** timestamped migration in `functions/supabase/supabase/migrations/` using `YYYYMMDDHHMMSS_<name>.sql` (latest: `20261227000200_check_in_timers.sql`).
  - Target the `agap` schema (keep `SET search_path = agap, public;` / `RESET search_path;` as appropriate).
  - Do not blindly overwrite existing applied migrations with output from `functions/scripts/postgres-schema.mjs`; use that script only as a reference for SQLite-to-Postgres type mappings (`INTEGER`/`BOOLEAN` -> `BIGINT`, `DATETIME` -> `TEXT`, `REAL` -> `DOUBLE PRECISION`, `window` quoted).
- If you edited any `functions/shared/*.mjs` file alongside the schema change, run `npm --prefix functions run prepare:deploy`.

## 3. Android Room (`android/`)

1. Add `Migration<Old>To<New>.kt` under `android/app/src/main/java/com/travelingsalesman/agap/data/local/migration/` (latest: `Migration15To16.kt`) and register it in `DatabaseModule.kt`.
2. Bump the Room database version; let KSP regenerate the exported JSON in `android/app/schemas/com.travelingsalesman.agap.data.local.AgapDatabase/` — never hand-edit schema JSONs.
3. Add or update a migration unit test in `android/app/src/test/java/com/travelingsalesman/agap/data/local/migration/` (following `Migration13To14Test.kt`).

## 4. Verify

Run only the checks matching the layers touched:
- Backend SQLite: `cd backend && go test ./...`
- Hosted API & Supabase: `npm --prefix functions run prepare:deploy`, then `npx --yes firebase-tools@15.15.0 emulators:exec --config functions/firebase/firebase.json --project demo-agap-switch --only firestore "npm --prefix functions test"` (and validate migration dry-run in CI before merging).
- Android Room: `cd android && .\gradlew.bat :app:testDebugUnitTest :app:assembleDebug` (Linux/macOS: `bash ./gradlew --no-daemon "-Dorg.gradle.java.home=$JAVA_HOME" ...`).
