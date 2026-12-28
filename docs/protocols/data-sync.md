# AGAP Data Synchronization & Gateway Enrichment Guide

## 1. Overview

AGAP seamlessly bridges offline Bluetooth Low Energy (BLE) store-and-forward telemetry with the online backend server using an asynchronous **Gateway Shortcut & Minimal-to-Full Enrichment** pipeline.

---

## 2. Gateway Shortcut Flow

When an emergency occurs offline:

```text
Citizen (Offline)
    │  [21-Byte BLE SOS Packet]
    ▼
Peer Relay Node (Offline)
    │  [Moves into cellular coverage / Wi-Fi]
    ▼
Gateway Node (Online)
    │  [POST /api/v1/telemetry/uplink]
    ▼
AGAP Backend Server
    │  [Stores MINIMAL Report, triggers WebSocket alert]
    ▼
Admin / Dispatcher Dashboard
```

1. **BLE Mesh Transport**: The 21-byte BLE packet containing the `transport_token`, E7 coordinates, emergency classification, and location source propagates hop-by-phone.
2. **Live Location**: While offline, a moving person's phone re-issues the same SOS with a new position (see [BLE protocol, section 7.1](ble-protocol-v2.md#71-live-location-while-offline)). Gateways upload it to `/telemetry/uplink`, which updates the existing incident.
3. **Gateway Ingestion**: Any AGAP node (Citizen, Responder, or Admin device) that receives the BLE packet and possesses an active internet connection acts as an automatic **Gateway Ingestion Node**.
4. **Minimal Uplink**: The gateway posts the raw packet metadata to `POST /api/v1/telemetry/uplink`.
5. **Minimal Incident Creation**: The backend creates an incident with `data_level = MINIMAL`, linking it to the 6-byte `transport_token`.
6. **Wrong Values**: The gateway did not write the packet and cannot correct it, so one wrong value must not cost an SOS. The hosted API leaves out a position or device ID that cannot be right, and lists an unknown type as an accident with a note for dispatchers. In `POST /api/v1/mesh/events/batch` it skips events with wrong values and records the rest.
7. **Refused Packets**: When the server refuses a packet (HTTP 400), the gateway keeps it, but uploads all others first. It then tries the refused ones again. After each refusal it waits 15 minutes, or until the app restarts. After any other failure, the gateway stops and retries the same packet later.

---

## 3. Full-Detail Enrichment Sync

When the originating Citizen device regains cellular data or Wi-Fi connectivity:

```text
Citizen Device (Now Online)
    │  [Syncs pending local reports]
    │  [POST /api/v1/incidents/enrich]
    ▼
Backend Server
    │  [Matches transport_token]
    │  [Upgrades MINIMAL -> FULL report]
    ▼
Updated Dashboard (Shows Citizen Name, Phone, Address, Full Notes)
```

1. **Token Matching**: The Citizen device sends its full local incident payload (including citizen identity, phone number, description notes, detailed address fields) along with the original `transport_token`.
2. **In-Place Upgrade**: The backend matches the existing `MINIMAL` record by `transport_token`, updates its fields to `data_level = FULL`, and broadcasts an `INCIDENT_UPDATED` WebSocket event.
3. **No Duplication**: Strict database uniqueness on `transport_token` prevents duplicate incident creation.
4. **Refused Reports**: When the server refuses a phone's own SOS or report (HTTP 400), the app says so instead of only looking for a nearby device. It keeps the report, but uploads all others first. It then tries the report again, at most every 15 minutes. After any other failure, the phone stops and retries the same report later.
5. **Added Types**: An incident has one of the five standard types, but an administrator can add emergency types. The hosted API lists an added type under the standard type of its agency:

   | Agency of the added type | Listed as |
   | --- | --- |
   | `POLICE` | `CRIME` |
   | `FIRE` | `FIRE` |
   | `MEDICAL` | `MEDICAL` |
   | `DRRMO` | `DISASTER` |
   | `RESCUE`, `VOLUNTEER` or none | `ACCIDENT` |

   - The report keeps the real code. A note with the type's name goes into the incident's status history and the administrators' notification.
   - Letter case does not matter, because the SOS button sends codes in capitals. A type that was switched off still counts, because phones keep it. A phone can also still have a type that was deleted: its SOS is listed as an accident, and the note gives the code instead of the name.
   - A relayed SOS cannot name an added type, so it is first listed as an accident of unknown type. When the sender's own report arrives, the server corrects the listed type, adds the note to the history, and sends administrators an `INCIDENT_TYPE_UPDATED` notification.

---

## 4. Downward Resolution Propagation

When an Admin or Responder resolves an incident on the online dashboard:

1. **Backend Status Update**: The backend updates the incident status to `RESOLVED` in SQLite/PostgreSQL.
2. **WebSocket Push**: Active online Responder devices receive an instant status push notification.
3. **Offline BLE Quench**: Online Responder Android devices emit a 13-byte `STATUS RESOLVED` BLE broadcast packet.
4. **Terminal Suppression**: Nearby offline mesh nodes receive the `STATUS RESOLVED` packet, update local tombstones, and quench active SOS forwarding for that transport token.
5. **Without a WebSocket**: The hosted API has none. There the Android app's background sync also fetches broadcasts and notifications, so on any page a citizen learns that a unit was sent or that the status changed, and the people of a unit learn about their new task. It asks for them at most once a minute while the app is open, and about every 15 minutes when it is closed. A broadcast that the server no longer lists has ended.
6. **New Tasks Ring**: When a unit is sent to an incident, the phones of its people show a notification with sound. Tapping it opens the incident.
   - **Push**: After the hosted API saved the task, it sends each person's notification through Firebase Cloud Messaging. The phone usually rings within seconds, also while it sleeps or AGAP is closed. The message has the same fields as in `GET /notifications`.
   - **Which phone**: A responder's app gives the server its Firebase installation ID with `PUT /users/me/push-registration`. The server keeps it with that sign-in and removes it at sign-out. The phones of other roles never register with Firebase.
   - **Backup**: The responder's home page asks for new tasks every 5 seconds while it runs, and the background sync above also rings for a task that push did not bring. Tasks that are completed, cancelled, or already read stay silent, and so does the first list after signing in.
   - **Once per task**: Push and sync use the server ID of the notification. Whichever saves it on the phone first rings. An incident that reaches the phone together with its task does not ring as a new SOS too.
   - **After signing out**: Nothing rings. If the server could not be told about the sign-out, the app ignores the next task that arrives and removes the phone from Firebase.
   - **Limits**: Push needs the [Firebase setup](../deployment/hosted-deployment.md#ring-responders-phones-for-new-tasks-optional) and a phone with Google Play services. After a force stop in the phone's settings, Android delivers nothing until someone opens AGAP again.
