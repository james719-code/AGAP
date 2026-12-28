# Check-in timer: server side

A citizen arms a timer. If they have not checked in 5 minutes after the due time, the server raises one SOS for them, even if the phone is off or destroyed. The hosted API and the Go backend behave the same, except that the Go backend refuses types that an administrator added.

**Do not promise server protection unless `server_timer.running` is `true`.** Every timer reply includes it. It is `true` only if a worker finished a run in the last 5 minutes, so it reflects what is really happening, not a setting. When it is `false`, the timer is still stored, but the phone must rely on its own timer and say so.

## Endpoints

All need a signed-in user. Paths are under `/api/v1`.

| Request | Body | Does |
| --- | --- | --- |
| `GET /check-in-timers` | | The caller's latest timer in any state, or `null` |
| `POST /check-in-timers` | see below | Arms a timer (`201`). Repeating the same request returns the stored timer (`200`). |
| `POST /check-in-timers/{report_uuid}/check-in` | none | Ends it safely |
| `POST /check-in-timers/{report_uuid}/cancel` | none | Ends it safely |
| `PUT /check-in-timers/{report_uuid}/extend` | `{"due_at": "..."}` | Moves the due time later |
| `PUT /check-in-timers/{report_uuid}/location` | the four position fields | Refreshes the last known position. An older one is ignored. |

Arming:

```json
{
  "report_uuid": "0b7c0c52-6a0e-4f0e-9d53-0d6f0f6b1c11",
  "transport_token": "a73c91f2084d",
  "emergency_type": "CRIME",
  "due_at": "2026-12-27T21:30:00+08:00",
  "note": "Jeepney from Daraga",
  "latitude": 13.1391,
  "longitude": 123.7438,
  "gps_accuracy_meters": 12,
  "location_observed_at": "2026-12-27T19:02:10+08:00"
}
```

Reply, the same shape for every endpoint:

```json
{
  "timer": {
    "report_uuid": "0b7c0c52-6a0e-4f0e-9d53-0d6f0f6b1c11",
    "transport_token": "a73c91f2084d",
    "status": "ARMED",
    "due_at": "2026-12-27T13:30:00.000Z",
    "raise_at": "2026-12-27T13:35:00.000Z",
    "emergency_type": "CRIME",
    "note": "Jeepney from Daraga",
    "latitude": 13.1391,
    "longitude": 123.7438,
    "gps_accuracy_meters": 12,
    "location_observed_at": "2026-12-27T11:02:10.000Z",
    "incident_id": null,
    "created_at": "2026-12-27T11:02:12.000Z",
    "closed_at": null
  },
  "server_timer": { "running": true, "last_run_at": "2026-12-27T11:02:00.000Z" },
  "grace_seconds": 300,
  "server_time": "2026-12-27T11:02:12.000Z"
}
```

Compare `server_time` with the phone's clock. A wrong phone clock makes `due_at` wrong too. The Go backend may omit zero milliseconds, so parse times instead of comparing text.

A `409` has the same shape plus `error` and `code`:

| `code` | Meaning |
| --- | --- |
| `SOS_ALREADY_RAISED` | The SOS exists and **stays open**. Show the incident; do not show "checked in". |
| `TIMER_ACTIVE` | The citizen already has an active timer, returned in `timer` |
| `TIMER_CLOSED` | It was already checked in or cancelled |
| `IDS_IN_USE` | Create new IDs and try again |

Others: `400` for a bad value, `403` if a non-citizen arms a timer, `404` for a timer that does not exist or belongs to someone else.

## States

`ARMED` ends as `CHECKED_IN`, `CANCELLED` or `RAISED`. Checking in or cancelling twice returns `200` with the state it already has. In the first moments of `RAISED`, `incident_id` may still be `null`. Checking in or cancelling erases the timer's note and position.

## Limits

- One active timer per citizen.
- `due_at` must be in the future and within 24 hours. An extension must also be within 24 hours of now, and not earlier than the current due time.
- Times must include `Z` or an offset.
- `note`: 500 characters.
- `emergency_type`: `CRIME`, `MEDICAL`, `ACCIDENT`, `DISASTER`, `FIRE`, or the code of a type that an administrator added. The SOS of an added type is listed [under the type of its agency](../protocols/data-sync.md#3-full-detail-enrichment-sync). If the type was deleted, before or after the timer was armed, the SOS is still sent, as an accident with a note that gives the code.
- IDs: up to 128 lower-case letters, digits, `_` and `-`. Create them when the timer is armed.
- Leave out the position if there is none. `0,0` counts as none when arming and is refused as a refresh.

## The phone's own copy

If the phone also sends the SOS, online or over the mesh, it must use the timer's `report_uuid` and `transport_token`. Whichever arrives first, there is one incident. Start its `description` with `Missed check-in`: the server adds its own text only when the description is empty.

The server's SOS is a normal report with `submission_type` `CHECK_IN_TIMER`. Its description gives the due time, the note, and the age of the position. With no position it has `location_source` `UNKNOWN` and null coordinates.

## The Android timer

- Home > Check-in timer. The time must be 10 minutes to 24 hours ahead.
- The phone sends its own SOS 5 minutes after the due time, online or over the mesh. It does not wait for the server.
- **Exact alarms:** from Android 14 the person must allow them in Settings. Without that, Android may delay an alarm by three quarters of its wait, so AGAP wakes in shorter steps. That leaves about 10 minutes, or more when the phone is saving battery, and the screen says so. Turning the permission off later cancels the alarm until AGAP is opened.
- **Force stop:** Android cancels the alarms until AGAP is opened again.
- **Phone off past the deadline, server not protecting it:** when the phone is back on, AGAP asks for a check-in and sends the SOS 5 minutes later. Alarms return after a restart only once the phone has been unlocked.
- **Position:** saved when the timer is set or changed, when AGAP is opened, and at each reminder. Android may refuse a position in the background, so it can be old. The SOS says when it was recorded.
- **Signed out:** the SOS is saved but not sent until the next sign-in, so AGAP warns before logging out.
- Checking in needs the app open, so a locked phone must be unlocked first.

Dispatchers see "Missed check-in" in the incident list, details and map. An SOS that only came through a relay lacks the label, because the 21-byte packet has no room for text. The label appears once the phone or the server timer reaches the server.

## What does not work

- **Offline:** arming, extending, checking in and refreshing the position need the internet. If the phone never reached the server, the server knows nothing about the timer.
- **Checked in while offline:** the server still raises the SOS. Send the check-in as soon as there is a connection, and handle `SOS_ALREADY_RAISED`.
- **Server down or under maintenance:** nothing is raised until it returns. Overdue timers are then raised within about a minute, so people who could not check in meanwhile cause false alarms.
- The SOS follows the end of the grace period by up to about a minute (30 seconds on the Go backend).

## Accounts

- **Suspended or rejected after arming:** the SOS is still raised, and its description says the account was no longer approved.
- **Deleted:** an administrator gets `409` while a timer is active, because deleting the account would delete the alert.

## Deployment

| Deployment | Schedule | Set up |
| --- | --- | --- |
| Cloudflare gateway with Supabase, or with Firestore on Netlify | Cron trigger in `wrangler.gateway.toml`, every minute. It calls the backend chosen by `AGAP_BACKEND`, and does nothing in maintenance. | Apply the database migration (Supabase) or deploy the Firestore indexes, deploy the API, then the gateway. No new secret: it uses `AGAP_GATEWAY_SECRET`. |
| Go backend | Built in, every 30 seconds | Nothing. The migration runs at startup. |
| Cloudflare `agap-api` (Turso) | Cron trigger in `wrangler.toml` | Apply SQLite migration `038` to the database first |
| Firebase `agapApi` (Turso) | `agapCheckInTimers` scheduled function | Same migration. Needs a billing plan that allows Cloud Scheduler. |
| Supabase `agap-api` (Turso) | **None** | `running` stays `false` |

The gateway calls `POST /internal/check-in-timers/run` on the backend with the `X-AGAP-Gateway` header. Without a configured secret the path answers `404`, and the gateway does not forward clients to it. Netlify and Supabase have no schedule of their own, because one there would also run on a standby.

The schedule adds about 1,440 calls a day to the active backend. On Firestore, each also makes one write. Check this against the free limits, Netlify credits above all.

After deploying, call `GET /check-in-timers` twice, a few minutes apart, and confirm that `last_run_at` moves.

Code: `functions/shared/check-ins.mjs`, `functions/shared/firestore-check-ins.mjs`, `backend/internal/service/check_in_timer_service.go`, and `core/checkin/` in the Android app.
