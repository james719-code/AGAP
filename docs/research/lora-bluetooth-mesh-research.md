# AGAP Research: Extending the Bluetooth Mesh with LoRa

**Research date:** 25 November 2026 (Philippines)  
**Project:** AGAP — Accelerated Geolocation-based Assistance and Protection  
**Status:** Technically feasible; conditional recommendation for a prototype. Hardware and field performance have not been tested.  
**Decision:** Add LoRa as an optional long-distance bridge between existing AGAP mesh communities. Do not replace the phone-to-phone mesh or require a radio for every citizen.

**Procurement update:** See the [Philippine hardware procurement research](lora-hardware-procurement-ph.md) for current supplier links, exact part numbers, availability, and full costs. The **Seeed XIAO ESP32S3 + Wio-SX1262 kit (SKU 102010611)** is the new best-value candidate at an indexed ₱681.80 per kit; three kits can be ordered at an estimated ₱2,045.40 in merchandise, subject to checkout, compliance and import requirements. The Heltec design below remains a valid alternative, not the cheapest verified listing.

## 1. Executive conclusion

LoRa can complement AGAP's Bluetooth mesh, but LoRa and Bluetooth are different radio systems. A normal Android phone cannot directly send or receive sub-GHz LoRa packets using its Bluetooth radio. An intermediate device must contain both a Bluetooth-capable microcontroller and a LoRa transceiver.

The simplest prototype uses **two identical ESP32-S3 + SX1262 development kits** (Seeed XIAO ESP32S3 + Wio-SX1262 or Heltec WiFi LoRa 32 V3), two existing Android phones, and matching antennas. A bridge near a citizen or a community relay receives an AGAP packet over BLE; it transfers the packet across a LoRa link to a second bridge, which delivers it to an AGAP responder phone over BLE. Both phones can be offline. A responder phone that later obtains Internet access can use AGAP's existing backend synchronization.

This addresses one of the largest limitations of phone-only relaying: two groups of phones that cannot reach one another over Bluetooth can potentially communicate through two strategically installed bridges. It does **not** address a citizen who is outside Bluetooth range of every phone and bridge, and it does not guarantee emergency delivery.

## 2. Existing AGAP design: repository findings

The current Android implementation differs in an important way from the original README's description of distress packets in advertisements. The actual code implements a custom application-level store-and-forward mesh, not the standardized Bluetooth SIG Mesh Protocol.

| Existing component | Current repository evidence | Implication for LoRa |
| --- | --- | --- |
| Preferred offline transport | `BleMeshManager.kt`: Google's Nearby Connections `P2P_CLUSTER`; its BLE/Wi-Fi mechanisms are managed by Google Play services. | Keep unchanged. A bare ESP32 is not a drop-in Nearby Connections participant. |
| Native fallback | `BleMeshManager.kt`: BLE advertising for peer discovery, then native GATT writes for packet delivery. | Best integration point for a microcontroller bridge. |
| Presence discovery | `BlePeerBeaconCodec.kt`: 9-byte beacon with version and stable 6-byte relay identity. | A bridge requires its own provisioned, persistent identity and AGAP-compatible discovery. |
| Packet codec | `BleMeshPacketCodec.kt`: 21-byte emergency frames, 13-byte response frames, optional v3 extended origin identity. | Fits in a single typical LoRa packet, including reasonable transport overhead. |
| Receive and relay processing | `BlePacketProcessor.kt`, `BleRelayScheduler.kt`: shared processing, deduplication, hop limits, expiry, role-based visibility and relay queue. | Replicate the necessary routing invariants in bridge firmware; reuse the Android processing path. |
| Acknowledgements | `BleMeshManager.kt` and transfer review: receipt requires remote application persistence or previously held duplicate. | A bridge must acknowledge custody only after storing validated data; radio transmission is not equivalent to delivery. |
| Backend | `docs/protocols/data-sync.md`: token-based minimal uplink and full-detail enrichment. | Existing Android gateway can upload a packet received from a LoRa bridge without a new public LoRaWAN service. |

Repository references: [BLE v2 specification](../protocols/ble-protocol-v2.md), [test vectors](../protocols/ble-protocol-v2-test-vectors.json), [data synchronization](../protocols/data-sync.md), [Bluetooth transfer review](../../android/docs/archive/bluetooth-transfer-review-2026-10-28.md), and [Bluetooth optimization](../../android/docs/archive/bluetooth-optimization-2026-10-31.md). Android source: [`core/bluetooth`](../../android/app/src/main/java/com/travelingsalesman/agap/core/bluetooth/).

### Packet compatibility

| AGAP logical packet | Current payload size | LoRa suitability |
| --- | ---: | --- |
| `SOS` / `INCIDENT_REPORT` v2 | 21 bytes | Excellent fit. |
| `ACK` / `STATUS` | 13 bytes | Excellent fit; must support the reverse path. |
| Extended emergency v3 | 22 bytes + origin identifier length (23–54 bytes with a nonempty 1–32 byte identifier) | Fits; retain the original bytes and account for privacy. |
| `ANNOUNCEMENT` | Emergency-style codec; not a priority for the first LoRa prototype. | Defer until the SOS and response path is validated. |

The SX1262 is designed for LoRa packet communication. Semtech publishes documentation both for normal packets and an application note for packets beyond 255 bytes [1]. AGAP's compact frames comfortably fit within a normal packet even when an independently designed bridge envelope is added. The final authenticated envelope must still be measured against the radio library and regional airtime constraints.

Do not assume all production SOS packets are exactly 21 bytes. The current codec's optional identity extension is a reason to test all relevant packet variants, not silently truncate bytes.

## 3. Proposed hybrid architecture

```mermaid
flowchart TD
    C[Citizen Android] <-->|Existing phone mesh| P[Nearby AGAP phone]
    P <-->|AGAP BLE GATT| A[Bridge A: BLE + LoRa]
    C -. Direct BLE when nearby .-> A
    A <-->|LoRa packet link| B[Bridge B: LoRa + BLE]
    B <-->|AGAP BLE GATT| R[Responder Android]
    R <-->|Internet when available| S[AGAP backend and dashboard]
```

**Example:** a citizen in a barangay sends an offline SOS using their normal AGAP app. A nearby AGAP phone or the citizen itself hands the packet to a barangay bridge. The bridge transfers custody to another bridge near a response center. The responder phone receives the same logical incident, including the citizen's original location, and sends an acknowledgement along the reverse path. There is no requirement for either bridge to have an Internet connection.

The BLE network covers local sections; LoRa supplies the longer radio link between sections. Each deployed bridge needs both an appropriate BLE coverage area and a working LoRa connection. A single bridge cannot span the gap if there is no receiving LoRa station. A bridge-equipped responder vehicle may be evaluated later, subject to coverage and authorization.

### Offline and online modes

| Situation | Route |
| --- | --- |
| Internet available | Existing AGAP online reporting; no LoRa dependency. |
| Internet unavailable; local phones nearby | Existing Nearby/BLE mesh. |
| Local mesh reaches a LoRa bridge | BLE to the bridge, LoRa to another bridge, BLE to responder/other AGAP phones. |
| Responder has Internet | Receiving responder AGAP app can synchronize the incident with the backend. |
| No reachable phone or bridge | Retain pending incident locally; no false delivery claim. |

## 4. Technology comparison

| Aspect | AGAP Nearby/BLE | Raw LoRa point-to-point | LoRaWAN |
| --- | --- | --- | --- |
| Device | Existing Android phone | Dedicated LoRa radio + controller | LoRaWAN end device, gateway, network server |
| Direct compatibility with phones | Native | No | No |
| Topology | Custom short-hop store-and-forward | A radio link; multi-hop needs application routing | Normally gateway-centered star-of-stars [2] |
| Data size / rate | Higher throughput; useful for richer local exchange | Small packet, low throughput, airtime increases for robust modes | Low-rate IoT telemetry, with region-dependent limits |
| Works without Internet | Yes | Yes | Possible with a local network server and local IP infrastructure; typical cloud deployments need backhaul |
| Best AGAP role | Primary offline access | Long-distance bridge for SOS/ACK/status | Optional future managed infrastructure |

The distinction matters: **LoRa is a physical-layer radio technology, not an automatic mesh routing protocol.** LoRaWAN is a different network protocol operating over LoRa. Its standard gateway/server architecture [2] makes it less convenient for the first completely offline, bidirectional AGAP bridge. An ordinary LoRa development board is also not a full multi-channel LoRaWAN gateway.

### Related system: Meshtastic

Meshtastic is an existing open-source example of phones connecting to dedicated radios using Bluetooth, Wi-Fi or USB, while the radios communicate using LoRa [3]. It establishes that the hybrid concept is practical. It also supports multi-hop messaging and demonstrates mature hardware choices.

However, stock Meshtastic firmware does not understand AGAP's GATT peer beacon, packet formats, incident lifecycle, or persistence-based acknowledgements. It is useful to evaluate the hardware and radio link, but would require a dedicated integration adapter or custom firmware to support AGAP. If considering its protocol or source code, separately review the licenses and the impact on AGAP's integration and data handling.

## 5. Hardware recommendation

| Hardware | Radios / platform | Advantages | Limitations | Recommendation |
| --- | --- | --- | --- | --- |
| **Seeed XIAO ESP32S3 + Wio-SX1262 (SKU 102010611)** | ESP32-S3, SX1262, BLE, Wi-Fi | Compact USB-C kit with two supplied antennas; indexed Philippine-facing distributor price ₱681.80 per kit. | No OLED, separate small antenna connectors, supplied LoRa FPC antenna intended for testing. | **Best-value prototype candidate**; see [procurement research](lora-hardware-procurement-ph.md). |
| Heltec WiFi LoRa 32 V3 (863–928 MHz variant) | ESP32-S3, SX1262, BLE, Wi-Fi | Integrated LoRa antenna connection, USB-C, display, battery interface; no separate radio wiring; official price USD 17.90–19.90 [4]. | ESP32 has higher active consumption than an ultra-low-power MCU. Vendor cautions against relying on concurrent Wi-Fi and BLE on V3. | Convenient OLED-equipped alternative; use Android for Internet backhaul. |
| LILYGO T3-S3 with SX1262 | ESP32-S3, BLE/Wi-Fi, LoRa | Alternative integrated board, microSD on documented variants, established radio board ecosystem [5]. | Multiple transceiver variants: verify exact board revision and band before ordering. | Suitable alternative. |
| RAK WisBlock RAK4631 + compatible base board | Nordic nRF52840 BLE, SX1262 | Designed for low-power BLE and LoRa; modular power and sensor options [6]. | Additional base board, power design and firmware learning; no onboard Wi-Fi. | Better candidate for a later battery/solar field pilot. |
| Existing ESP32 (BLE-capable) + suitable SX1262 or SX1276 module | Separate MCU and SPI-connected transceiver | Reuses components if already owned; potentially low cost. | Custom wiring, voltage, radio interface, antenna and enclosure work; more integration risk. | Useful for an experienced hardware team or accessible spare parts. |

**Buy the same two board models and revisions for initial experiments.** Verify the RF hardware variant supports the Philippine 915–918 MHz band; do not confuse a 433 MHz-only radio with a 915 MHz-capable radio. The board alone is not proof of legal use or NTC approval.

### Original Heltec bill of materials (two-bridge prototype)

For the lower-cost Seeed option and current Philippine availability, use the [updated component-by-component procurement tables](lora-hardware-procurement-ph.md). The following Heltec-specific budget is retained as an alternative for comparison.

Prices are Philippine-peso planning estimates, not guaranteed offers. Local marketplace listings retrieved for Heltec-style V3 boards advertised about PHP 1,416–1,625 per board [7], and an imported listing advertised PHP 2,449 plus shipping [8]. Confirm authenticity, exact revision, stock, included antenna, delivery, and approval documents with the seller. The official manufacturer price is listed separately above.

| Item | Quantity | Estimated unit price | Estimated subtotal | Purpose |
| --- | ---: | ---: | ---: | --- |
| Heltec WiFi LoRa 32 V3, correct band variant | 2 | PHP 1,400–1,700 | PHP 2,800–3,400 | Bridge A and B |
| Matched LoRa antennas | 2 | Included if manufacturer's standard kit is supplied | PHP 0 | One antenna per LoRa board; verify package and band |
| USB-C data/power cables | 2 | PHP 100–200 | PHP 200–400 | Programming and power |
| Android phones with normal AGAP debug builds | 2 | Existing | PHP 0 | Citizen and responder endpoints |
| Development computer | 1 | Existing | PHP 0 | Build and flash firmware |
| **Bench prototype total** | | | **PHP 3,000–3,800** | Excludes shipping, approvals and spares |
| Quality USB power banks for field trial (optional) | 2 | PHP 500–900 | PHP 1,000–1,800 | Portable independent power; check low-load auto-shutoff |
| Protective cases (optional) | 2 | PHP 150–350 | PHP 300–700 | Protect electronics in supervised trials |
| **Portable prototype total** | | | **PHP 4,300–6,300** | Excludes rugged installation and regulatory costs |

The manufacturer says its standard V3 package includes a LoRa antenna, battery connector and headers [4]. If a seller omits these, budget separately. GPS modules, SIM cards, a paid network subscription, a Raspberry Pi, or a dedicated LoRaWAN gateway are **not** required for the initial design. AGAP already obtains its emergency coordinates from the citizen phone or the offline location selection flow. Do not substitute bridge GPS coordinates for the citizen's location.

For a later outdoor installation, add a properly designed enclosure, appropriate antenna and mounting, stable regulated power, surge/lightning protection as applicable, maintenance access, and a professionally reviewed power backup plan. Use manufacturer-approved batteries/cables; check connector polarity, never transmit without the correct antenna, and do not place unprotected lithium cells outdoors.

## 6. Philippine radio regulations: mandatory deployment gate

The Philippine NTC Memorandum Circular 03-08-2013 amended wireless data network rules to include the **915–918 MHz** band. It describes operation as open and unprotected subject to avoiding interference with authorized radio systems [9]. The 2024 national frequency allocation table also distinguishes point-to-point and point-to-multipoint allocations within this band [10]. The LoRa Alliance RP002-1.0.5 (2025) lists the Philippines under **AS923-3**, with the 915–918 MHz band for that plan [11]. These are mutually useful references, not blanket authorization for every configuration.

Important implications for AGAP:

- Do not select US915/AU915, EU868, or a generic 923 MHz preset simply because the hardware supports them. Regional variants and channel plans differ.
- A board's maximum output power is not the authorized radiated power. Antenna gain, channel occupancy, bandwidth, power, installation, equipment conformity/type approval, registration and licensing need to be reviewed against the applicable rules.
- Consult NTC Region V and the equipment vendor about the exact board, antenna, proposed point-to-point/multipoint use and emergency-service pilot. The original wireless data network rules and amendments [9, 12] must be read together; public outdoor installations are not automatically equivalent to consumer indoor equipment.
- Do not begin over-the-air field transmission until authorized operating conditions and equipment requirements have been confirmed. Use non-radiating or appropriately controlled tests meanwhile.

We have not verified product-specific NTC conformity or an applicable final power/duty-cycle limit for this prototype. This is an explicit procurement and field-test dependency, not a compliance certification.

## 7. Integration design and required software work

### Bridge firmware responsibilities

Use the ESP32-S3's native Bluetooth LE client/server capability [13] and an SX1262-capable radio driver. The ESP-IDF NimBLE stack is an appropriate candidate; validate library versions and the selected board support package before implementation. Firmware should have separate BLE, LoRa and durable-queue responsibilities behind a shared ingress validator.

1. Discover and connect to approved AGAP BLE peers and expose the compatible GATT receive service. Because normal AGAP prefers Nearby Connections and uses GATT as fallback, test actual bridge peer selection rather than assuming discovery alone is enough.
2. Receive and validate the compact AGAP bytes against the current codec and protocol test vectors. Negotiate sufficient GATT MTU for extended packets, including the maximum 54-byte frame. If packets are encrypted, allow at least 87 bytes ([encryption research](mesh-encryption-research.md)).
3. Persist accepted work before returning custody acknowledgement. Use stable bridge identity, bounded storage, retry limits, and power-loss-safe queue recovery.
4. Send only permitted emergency/status traffic across an authenticated, encrypted bridge transport. A radio TX completion indicates transmission, not receipt. Receiving firmware must validate authenticity and persist or confirm already-held data before sending its custody confirmation.
5. At the other bridge, transfer the preserved logical packet back to authorized AGAP peers over GATT. Pass it into the existing Android receive/persistence path, with appropriate bridge attribution.
6. Preserve the reverse path for ACK, status changes and incident termination. Do not originate responder/dispatch status unless authorized to do so.

### Routing consistency across BLE and LoRa

| Rule | Required behavior |
| --- | --- |
| Token | Preserve the original 6-byte transport token so existing backend upserts/enrichment remain idempotent. |
| Logical identity | Match current `seenIdentity()` logic: token + type; include status code for ACK/STATUS/ANNOUNCEMENT. Do not deduplicate all updates solely by token. |
| Hop budget | Current maximum is 15. Count each logical forwarding step exactly once across both radio systems; preserve the limit and regenerate the AGAP CRC when mutable header fields change. Document a precise ingress/egress boundary before coding. |
| Time limit | Do not restart the logical creation timestamp at a bridge. Preserve the 2-hour SOS and 1-hour ACK/STATUS limits; provision a trusted time source or persisted clock state and handle modulo time wrap. |
| Loop protection | Keep persistent seen state across transport boundaries and bridge restarts; never endlessly rebroadcast the same incident between BLE and LoRa. |
| Terminal state | Propagate verified `RESOLVED`/`CANCELLED` updates; maintain tombstones and prevent delayed SOS duplicates from resurrecting a report. |
| UI delivery states | Distinguish queued, bridge-custody confirmed, responder received, backend synchronized and actual assistance status. A radio or bridge ACK must not display "help is on the way." |

### Security and privacy — production blocker

The AGAP v2 codec's CRC is an error check, not encryption or proof of reporter identity. Increasing radio range also enlarges the area in which transmitted location data can be received. The origin identifier in extended packets introduces additional privacy considerations. Role-based UI visibility is not radio confidentiality.

**Encryption update (28 December 2026):** the [mesh encryption research](mesh-encryption-research.md) proposes a design for the points below. It is not built.

- Restrict initial tests to consented, synthetic incidents and approved equipment. Do not transmit real victim locations during an experimental field test.
- Define bridge provisioning, device trust, authorization, authenticated encryption, replay protection and key lifecycle using reviewed cryptographic libraries; do not invent cryptography or assume the LoRa physical layer provides it.
- Verify that status messages are authorized end to end and prevent false acknowledgement, cancellation or dispatch signaling.
- Assess the full path, including existing BLE transport. Encrypting only the LoRa segment does not make the complete AGAP mesh end-to-end encrypted.
- Use minimal metadata, retention/expiry policy, and redacted diagnostics; keep private enrichment data off the radio link.
- Complete security, privacy, reliability and operational reviews with the responder organization before proposing real emergency use.

### Android/backend changes

The first proof of concept should prioritize compatible GATT connectivity and reuse `BleMeshPacketCodec`, `BlePacketProcessor`, the existing relay queue/transfer gate, and token-based backend synchronization. A bridge discovery/capability and trust design, bridge-aware peer selection, delivery status and metrics are proposed Android work. Keep normal phone-to-phone Nearby and GATT behavior working when no bridge is present. Verify background operation under Android BLE restrictions [14]. No firmware or Android implementation has been added by this research document.

## 8. Range, throughput, power, and field limitations

LoRa's longer potential reach makes it attractive for connecting separated BLE islands; open-source projects document kilometer-scale communication under favorable conditions [3]. That is **not** a validated coverage estimate for Legazpi/Albay. Buildings, reinforced concrete, hills, antenna placement, terrain obstruction, interference, water/weather exposure, and installation conditions change link performance. Use an on-site survey rather than a vendor's best-case range.

| Constraint | Consequence | Prototype response |
| --- | --- | --- |
| Longer airtime than BLE; shared channel | Higher traffic can cause collisions and delay emergency packets. | Prioritize SOS and essential responses; bound retries and measure latency under concurrent reports. |
| A single transceiver does not transmit and receive at the same time | Reverse acknowledgement may contend with uplink traffic. | Account for turnaround, custody confirmation, loss and queueing. |
| Fewer BLE peers outside dense neighborhoods | Citizens may never reach bridge A. | Test local BLE access independently from long-range radio coverage. |
| Power outage | A bridge can become an unavailable dependency. | Independent power, persistent queue, health checks and fallback to the existing phone mesh. |
| Constant receive/scan operation | Battery runtime can be much lower than advertised sleep-only figures. | Measure actual board current under receive/relay duty; do not promise battery life from the chip's sleep current. |
| False incident or delivery state | Critical operational failure. | Test duplicates, expiry, authentication, terminal status, disconnection and restart before live use. |

## 9. Research and validation milestones

### Proposed goal (SMART acceptance criteria)

**Within four weeks of receiving two approved boards and confirming operating conditions**, demonstrate a two-bridge offline SOS and acknowledgement path with two existing AGAP phones, preserving incident identity, location semantics and lifecycle behavior. Treat the following metrics as proposed engineering targets, not measurements or safety guarantees.

| Week | Milestone | Acceptance evidence |
| --- | --- | --- |
| 1 | Procurement, compliance confirmation, bench setup | Two matching boards; approved RF configuration documented; packet-vector compatibility tested for 13, 21, and extended frames. |
| 2 | GATT-to-LoRa-to-GATT round trip | Citizen sends a synthetic SOS with Internet disabled; responder sees exactly one correct incident; reverse ACK arrives and is distinguished from bridge custody. |
| 3 | Fault and integration tests | Duplicate retransmissions, invalid data, expired packets, statuses, power cycle, and loss/retry; missing bridge does not break normal BLE/Nearby. |
| 4 | Authorized field comparison and recommendation | A documented BLE-only versus hybrid result with identical endpoint route, packet identities and measurement conditions. |

### Proposed validation matrix

| Test | Target / evidence |
| --- | --- |
| Compact and extended wire compatibility | Every applicable AGAP test vector matches on Android and firmware; no truncation. |
| Offline controlled run | At least 29 of 30 synthetic SOS attempts delivered (at least 95%); report failures, not just successful latency. |
| Reverse acknowledgements | At least 29 of 30 correctly correlated status round trips; no premature assistance status. |
| Latency | Report median/p95/max end-to-end delivery and round-trip time, including the number of failed attempts. Initial controlled-run target: p95 SOS delivery within 30 seconds. |
| Range | Test legal, representative short and progressively separated routes, for example 100 m, 500 m, and 1 km where permitted and safe; distinguish line of sight and obstructed sites. These are test distances, not expected guaranteed range. |
| Failure behavior | No resurrected resolved incidents, repeated active incident creation, or incorrectly acknowledged custody after deliberate restart/loss. |
| Load | Compare low traffic and several simultaneous synthetic reports; analyze congestion, retries and timeout outcomes. |
| Power | Measure sustained relay runtime with both BLE and LoRa enabled; target at least eight hours for a supervised portable pilot, then size any future backup against real consumption. |
| Existing phone network | Phone-to-phone Nearby/GATT works with bridges unavailable, including screen-off/background tests on multiple normal authenticated AGAP installations. |

For field comparisons, log sanitized token identifiers, sequence, radio RSSI/SNR, timestamps, bridge state, route, distance, delivery result and battery/energy observations. Compare success rate using **all attempted messages** as the denominator. A bench test and a 30-message trial do not establish reliability for emergency operations. AGAP's earlier Bluetooth review explicitly reports no completed peer transfers from its one-phone baseline; establish the real BLE baseline with multiple phones before claiming an improvement.

**Go/no-go:** Proceed to a larger, supervised pilot only if compatibility, bidirectional routing, durable custody, security/privacy review, meaningful field improvement and radio compliance are demonstrated. If the added hardware gives little improvement over the local mesh, continue with phone-only BLE and refine bridge placement or reassess the radio choice.

## 10. Research sources

All external sources were consulted on 25 November 2026. Vendor and marketplace information is indicative; specifications and prices must be verified against the actual order.

1. Semtech, [SX1262 LoRa transceiver and technical documentation](https://www.semtech.com/products/wireless-rf/lora-connect/sx1262) — datasheet and normal/extended packet documentation.
2. LoRa Alliance, [LoRaWAN L2 1.0.4 specification](https://lora-alliance.org/wp-content/uploads/2021/11/LoRaWAN-Link-Layer-Specification-v1.0.4.pdf) and [LoRaWAN topology overview](https://lora-alliance.org/about-lorawan-old/).
3. Meshtastic, [Getting started](https://meshtastic.org/docs/getting-started/) and [Introduction](https://meshtastic.org/docs/introduction/) — existing phone-to-radio hybrid architecture; not an AGAP compatibility claim.
4. Heltec, [WiFi LoRa 32 V3 product specification and packing list](https://heltec.org/project/wifi-lora-32-v3) — components, frequency variants, battery interface, manufacturer price and FAQ.
5. LILYGO, [T3-S3 documentation](https://wiki.lilygo.cc/products/t3-series/t3-s3/) and [Meshtastic T3S3 hardware notes](https://meshtastic.org/docs/hardware/devices/lilygo/lora/).
6. RAKwireless, [RAK4631 module documentation](https://docs.rakwireless.com/product-categories/wisblock/rak4631/) and [WisBlock power consumption guidance](https://learn.rakwireless.com/hc/en-us/articles/26743864007319-How-To-Reduce-Power-Consumption-of-WisBlock-Solutions).
7. Lazada Philippines, [ESP32 LoRa 915 MHz marketplace results](https://www.lazada.com.ph/tag/esp32-lora-915mhz/) — indicative board prices; not verified equipment conformity.
8. Fruugo Philippines, [Heltec V3 listing](https://www.fruugo.ph/lora32-v3-heltec-863-928mhz-esp32-lora-dev-board-sx1262-096-inch-oled-esp32-s3-wifi-bt-lora-kit-915mhz-v3/p-556645209-1124641147) — imported price and shipping example.
9. National Telecommunications Commission, [MC 03-08-2013, amendment to wireless data network rules](https://region7.ntc.gov.ph/wp-content/uploads/2024/01/MC_03-08-2013.pdf).
10. National Telecommunications Commission, [National Radio Frequency Allocation Table, revision 2024](https://www.ntc.gov.ph/wp-content/uploads/2024/PHILIPPINE%20TABLE%20OF%20FREQUENCY%20ALLOCATIONS/NRFAT_2024.pdf).
11. LoRa Alliance, [RP002-1.0.5 LoRaWAN regional parameters, country table](https://read.uberflip.com/i/1540208-rp002-1-0-5-lorawan-regional-parameters/19) — Philippines AS923-3 reference, not a regulatory permit.
12. National Telecommunications Commission, [MC 09-09-2003, Wireless Data Networks and Devices](https://region7.ntc.gov.ph/wp-content/uploads/2024/01/MC_09-09-2003-1.pdf) and [MC 03-05-2007, short-range devices](https://region7.ntc.gov.ph/wp-content/uploads/2024/01/mc_03_05_2007.pdf).
13. Espressif, [ESP32-S3 datasheet](https://documentation.espressif.com/esp32-s3_datasheet_en.pdf), [GATT client/server coexistence examples](https://docs.espressif.com/projects/esp-idf/en/latest/esp32s3/api-reference/bluetooth/esp_gattc.html) and [ESP32-S3 Bluetooth API](https://docs.espressif.com/projects/esp-idf/en/v4.4.8/esp32s3/api-reference/bluetooth/index.html).
14. Android Developers, [BLE background communication guidance](https://developer.android.com/develop/connectivity/bluetooth/ble/background); Google Developers, [Nearby Connections overview](https://developers.google.com/nearby/connections/overview); Bluetooth SIG, [Bluetooth Mesh networking primer](https://www.bluetooth.com/bluetooth-mesh-networking-primer/).

## Final recommendation

Start with two identical, appropriately approved ESP32-S3/SX1262 integrated kits; the [updated procurement research](lora-hardware-procurement-ph.md) identifies Seeed's XIAO ESP32S3 + Wio-SX1262 kit as the better-priced candidate, with an optional third spare at the shipping threshold. Implement a bounded, bidirectional proof-of-concept bridge using AGAP's current native BLE GATT transport and existing compact packet model, with authorized synthetic test traffic. A separate LoRaWAN infrastructure or a radio for every phone is unnecessary. Buy additional deployment nodes or design a rugged solar system only after the two-bridge experiment proves measurable benefit and meets the security, regulatory and product acceptance gates.
