---
name: hosted-api-change
description: Modify AGAP's canonical hosted API handlers in functions/shared/, restage generated provider copies for Firebase and Supabase, check Go backend parity, and verify with contract tests and Cloudflare Wrangler dry-run. Use when changing endpoints, auth, sync, or storage logic under functions/.
---

# Change the Hosted API

`functions/shared/` is the **single source of truth** for the hosted API across Cloudflare, Supabase, Firebase, and Netlify wrappers.

## 1. Edit Only Canonical Sources

- Modify handlers, routing, or storage logic in `functions/shared/*.mjs` (and provider wrapper files in `functions/cloudflare/`, `functions/supabase/`, `functions/firebase/`, or `functions/netlify/` only when provider glue itself changes).
- **Never edit** the gitignored generated copies directly:
  - `functions/firebase/runtime/shared/`
  - `functions/supabase/supabase/functions/_shared/`

## 2. Check Parity & Compatibility

- **Self-hosting is paused (see `AGENTS.md`).** Do not port changes to Go unless the user asks; note the gap in `backend/README.md` instead.
- Only when the user asks for Go parity: if the route contract (path, HTTP method, payload, status code, or authorization rule) changed, keep `backend/internal/handler/` and `backend/internal/service/` consistent so Go and hosted runtimes do not diverge.
- Preserve ownership scoping (`CITIZEN` vs. `RESPONDER` vs. `ADMIN`), idempotent UUID handling where already supported, and non-default secret/origin validation.
- If a schema change is required, follow the `add-db-migration` skill rather than editing applied migrations.

## 3. Restage Generated Copies

From the repository root:

```sh
npm --prefix functions run prepare:deploy
```

This runs `functions/scripts/stage.mjs` and copies `functions/shared/*.mjs` into both `functions/firebase/runtime/shared/` and `functions/supabase/supabase/functions/_shared/`.

## 4. Verify (Matches `.github/workflows/hosted.yml`)

1. Run the hosted contract tests with the Firestore emulator:
   ```sh
   npx --yes firebase-tools@15.15.0 emulators:exec --config functions/firebase/firebase.json --project demo-agap-switch --only firestore "npm --prefix functions test"
   ```
   (For a single test file: `node --experimental-sqlite --test functions/tests/<file>.test.mjs`.)
2. Validate the Cloudflare gateway Worker bundle without deploying:
   ```sh
   npx --yes wrangler@4.165.0 deploy --config functions/cloudflare/wrangler.gateway.toml --dry-run --outdir <temp-dir>
   ```
3. If `backend/` was also touched, run `cd backend && go test ./... && go build ./cmd/server`.
4. Confirm no `.env*`, `.dev.vars*`, `wrangler.gateway.local.toml`, or snapshot files are staged.
