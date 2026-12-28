# AGAP BLE Mesh Protocol v2 Specification

## 1. Overview

AGAP (Accelerated Geolocation-based Assistance and Protection) uses a lightweight, peer-to-peer Bluetooth Low Energy (BLE) store-and-forward mesh network to relay emergency distress telemetry when cellular networks or mobile internet access are unavailable.

Protocol Version 2 replaces legacy 12-byte packets with:
1. **21-Byte Emergency Distress Packet** (`SOS` and `INCIDENT_REPORT`)
2. **13-Byte Downward Response Packet** (`ACK` and `STATUS`)

> [!IMPORTANT]
> **No Encryption Claim**: BLE v2 transport packets use **CRC-16/CCITT-FALSE** for corruption detection across broadcast hops. They are not encrypted or authenticated over the air in v2. Do not claim BLE transport encryption.

---

## 2. Emergency Packet Format (21 Bytes)

The 21-byte emergency packet fits within standard BLE advertising payload limits and carries high-precision E7 coordinates alongside horizontal accuracy metadata.

### 2.1 Field Layout

| Byte(s) | Size (Bytes) | Field Name | Description |
|---|---:|---|---|
| `0` | 1 | Header | Protocol version, packet type, emergency type, immediate danger bit |
| `1` | 1 | Metadata | Subject relation, hop count (4 bits), location source (2 bits) |
| `2–7` | 6 | Transport Token | 6 random binary bytes (48-bit unique transport identifier) |
| `8–11` | 4 | Latitude E7 | `int32` signed big-endian integer (`round(lat * 10,000,000)`) |
| `12–15` | 4 | Longitude E7 | `int32` signed big-endian integer (`round(lon * 10,000,000)`) |
| `16` | 1 | Location Accuracy | Unsigned byte (0–254 meters; 255 = unknown/unavailable) |
| `17–18` | 2 | Creation Time Slot | `uint16` big-endian minutes since the Unix epoch, modulo 65536 |
| `19–20` | 2 | CRC-16 | `uint16` big-endian CRC-16/CCITT-FALSE over bytes 0..18 |

Total Length: **21 Bytes**

---

## 3. Byte 0 & Byte 1 Bit Layouts

### 3.1 Byte 0 (Header)
```text
Bits 7..6 : Protocol Version (10 = Version 2)
Bits 5..4 : Packet Type
            00 = SOS
            01 = INCIDENT_REPORT
            10 = ACK
            11 = STATUS
Bits 3..1 : Emergency Classification Type
            000 = UNKNOWN
            001 = MEDICAL
            010 = ACCIDENT
            011 = FIRE
            100 = DISASTER
            101 = CRIME
            110 = RETIRED (was LOCATION_UPDATE; see section 7.1). Never send; receivers drop it.
            111 = ANNOUNCEMENT (Android admin alerts)
Bit 0     : Immediate Danger Flag (1 = Immediate Life-Threatening Danger, 0 = Standard)
```

An SOS with type `UNKNOWN` is a real SOS, and receivers treat it like any other. Phones send it for every type without a code of its own, such as one an administrator added. The hosted API lists it as an accident and tells dispatchers that the type is not known, until the sender's own report [names the type](data-sync.md#3-full-detail-enrichment-sync).

### 3.2 Byte 1 (Metadata)
```text
Bits 7..6 : Subject Relation
            00 = SELF
            01 = OTHER_PERSON
            10 = PUBLIC_OR_UNKNOWN
            11 = RESERVED
Bits 5..2 : Hop Count (0..15, incremented per hop)
Bits 1..0 : Location Source
            00 = GPS
            01 = MAP_PIN
            10 = BARANGAY_REFERENCE
            11 = UNKNOWN
```

---

## 4. Response Packet Format (13 Bytes)

`ACK` and `STATUS` response packets provide downward multi-hop acknowledgement and status propagation without resending coordinate data.

### 4.1 Field Layout

| Byte(s) | Size (Bytes) | Field Name | Description |
|---|---:|---|---|
| `0` | 1 | Header | Protocol version (10), packet type (`10`=ACK, `11`=STATUS) |
| `1` | 1 | Metadata | Hop count (4 bits), flags |
| `2–7` | 6 | Target Report Token | Matches the 6-byte transport token of the target report |
| `8` | 1 | Status Message Code | Enum status/predefined message code (`1`=SOS_RECEIVED, `2`=HELP_EN_ROUTE, `6`=RESOLVED, `7`=CANCELLED, etc.) |
| `9–10` | 2 | Creation Time Slot | `uint16` minute count slot of response creation |
| `11–12` | 2 | CRC-16 | `uint16` CRC-16/CCITT-FALSE over bytes 0..10 |

Total Length: **13 Bytes**

---

## 5. Location Source Rules

Every emergency packet explicitly specifies its `location_source`:

1. **`GPS` (`00`)**: Exact GNSS fix. `latE7` & `lonE7` contain high-precision fixed point. `accuracy` stores measured accuracy in meters (0–254).
2. **`MAP_PIN` (`01`)**: Citizen manually tapped position on offline map. `accuracy` is set to `255` (unknown/manual).
3. **`BARANGAY_REFERENCE` (`10`)**: Representative centroid coordinate of selected Barangay from offline cache. `accuracy` is set to `255`.
4. **`UNKNOWN` (`11`)**: Location unavailable. `latE7` & `lonE7` are set to `0, 0`. `accuracy` is set to `255`. Receivers **MUST NEVER** plot `(0,0)` on maps.

A latitude beyond ±90 or a longitude beyond ±180 is not a place. Receivers keep and relay such an SOS as `UNKNOWN`, without the position.

> [!CAUTION]
> Devices must never silently substitute sample, default home, or relay device coordinates for an emergency location.

---

## 6. Privacy & Silent Background Relay

Citizen mobile devices participate in the mesh as store-and-forward relays under strict privacy boundaries:

- **Silent Background Relay**: Relay citizen devices forward packets in the background without launching intrusive popups or displaying another citizen's emergency UI.
- **Data Minimization**: Relay citizen nodes store only raw transport bytes, transport tokens, hop counts, and deduplication timestamps.
- **No PII Exposure**: Citizen devices MUST NOT store or display another person's name, profile, phone number, text description, medical info, or images.

---

## 7. Time-Bounded Relaying & Deduplication

AGAP avoids indefinite relaying to preserve battery and prevent network congestion:

- **SOS / Incident Packet TTL**: 2 Hours (configurable)
- **ACK / STATUS Packet TTL**: 1 Hour (configurable). A closing `STATUS` (`6` or `7`) lasts 2 hours, as long as the SOS copies it has to stop.
- **Maximum Hops**: 15 Hops max
- **Deduplication Table**: Keyed by `(transport_token, packet_type)`, plus the creation time slot for `SOS` and the status code for `ACK` / `STATUS`. Duplicate packets within TTL are dropped.
- **Clock Tolerance**: Time slots are compared as signed 16-bit differences. A packet up to 15 minutes ahead of the receiver's clock is accepted.

### 7.1 Live Location While Offline

When a person with an active SOS moves and cannot reach the server, their phone re-issues the **original SOS packet**: same transport token and emergency type, new coordinates, accuracy and creation time slot, hop count 0.

1. **Rate**: At most one packet per time slot (one minute). A position that misses its slot is retried in the next one, so the place where someone stops is still sent.
   - **Staying still**: While the SOS is open, the last position is re-issued every 30 minutes for up to 72 hours after the SOS was raised. Without this, the SOS of someone trapped would expire after 2 hours. Repeats continue after a phone restart once the phone has been unlocked, with accuracy sent as unknown. An SOS that never had a position is repeated as `UNKNOWN`.
2. **Queueing**: The relay queue holds one row per SOS token. A newer position replaces the older one in it, and goes to every neighbour again.
3. **Receiving**: A newer slot updates the incident already held for that token. It never creates a second one. A phone that missed the first packet creates the incident from the update.
4. **Ordering**: A packet older than one already seen for the same token is acknowledged and discarded, not relayed.
5. **Unknown positions**: Location source `UNKNOWN` or `(0,0)` never overwrites a known position.
6. **Older app versions** treat the repeat as a duplicate and drop it, so they do not carry updates onward.
7. **Gateways** upload the position with `location_observed_at`. The server moves an incident only if it is open, the packet names the device that raised it, and the position is newer than the stored one.

> [!WARNING]
> Packets are not authenticated. Matching the origin device stops accidental mix-ups, but someone nearby who captures an SOS could forge an update for it, just as they could forge an SOS.

### 7.2 Who Gets a Copy

A phone acknowledges a packet that it saves, and also one that it already holds. So an acknowledgement does not mean that the packet got any further. If each phone passed a packet on only once, a group of linked phones would send it round until it came back to one that had it. A responder or bridge beside the group would never get an SOS, and the person who sent it would never get the reply.

1. **SOS, replies (`ACK`, `STATUS`) and incident reports**: Go once to every neighbour, including those that arrive later. The phone keeps its copy until the packet expires or a closing `STATUS` takes its place. It also drops an SOS or incident report that it has uploaded, but not the replies: the person waiting for them may be offline.
2. **Announcements**: Go to three neighbours.
3. **Source**: A packet is not sent back to the phone it came from. This goes by packet, not by token: a reply has the same token as the SOS it answers, and has to reach the phone that sent that SOS.
4. **Order**: A packet that the phone has not handed on yet goes before further copies of another. Further copies of replies and incident reports go last, so that they cannot hold up an SOS or the message that closes it. Neighbours connected through Nearby go before those on plain Bluetooth.
5. **Pace**: The first six tries follow each other directly. After that there is one every 30 seconds, so a crowd does not fill the air.
6. **Failures**: A neighbour that failed is tried again after 1 second, then after twice as long each time, up to 5 minutes. While nobody has the packet, the wait is at most 5 seconds. Neighbours that were not tried yet go first.

---

## 8. Terminal Status & Stale Packet Suppression

When an incident reaches a terminal state (`RESOLVED` or `CANCELLED`):

1. A `STATUS` packet with status code `RESOLVED` (`6`) or `CANCELLED` (`7`) goes to every neighbour, like the SOS itself (section 7.2), so that it catches up with every copy. These two codes are always sent as `STATUS`, even if the server lists the reply as an `ACK`: phones do not pass an `ACK` on once the SOS is closed.
2. The sending device and every receiving one record a **Terminal Tombstone** (`transport_token`, `terminal_status`, `tombstone_expires_at` = +96 hours). This outlasts the 72 hours an open SOS may be repeated, so a sender that missed the closing message cannot reopen it.
3. Active relay queues purge every other packet with that transport token: the SOS or incident report, and earlier replies to it.
4. If an older, delayed `SOS` packet with the same transport token arrives later, it is **suppressed** and will not recreate an active incident on Responder or Admin dashboards.

---

## 9. Error Detection (CRC-16)

All v2 packets append a 16-bit CRC-16 checksum using the **CRC-16/CCITT-FALSE** polynomial (`0x1021`, initial value `0xFFFF`, no bit reversal). Packets failing CRC validation MUST be discarded immediately.
