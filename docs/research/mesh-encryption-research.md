# AGAP Research: Encrypting the Bluetooth Mesh and LoRa Bridge

**Research date:** 28 December 2026  
**Status:** Possible. This is a design only, and nothing in it is built. Anyone nearby can still read mesh packets, so public text must keep saying so.  
**Related:** [LoRa bridge plan](../../plan/README.md), [LoRa feasibility research](lora-bluetooth-mesh-research.md), [current packet format](../protocols/ble-protocol-v2.md)

## 1. Short answer

Yes, AGAP can encrypt the mesh, and it needs no new hardware. It takes three parts, because each one solves a different problem.

| Part | What it does | Size |
| --- | --- | --- |
| **Signed replies** | Phones obey "resolved" or "help is on the way" only when a real responder phone or the server sent it | 13 bytes today, 79 signed |
| **Locked bridge link** | LoRa bridges share a secret key, so outsiders cannot read or insert radio traffic | 16 more bytes per radio packet |
| **Sealed SOS** | Only approved responders, admins and the AGAP server can read the location, emergency type and phone ID. Phones and bridges that carry the SOS cannot. | 50 bytes today, 87 sealed |

**Build signed replies first.** Signing is not encryption, but it closes the most dangerous gap: today, a forged "resolved" message can stop a real SOS.

## 2. What is protected today

Checked in the code on 28 December 2026.

| Where | Today | Gap |
| --- | --- | --- |
| Phone to server | HTTPS. A hosted build fails unless its API address starts with `https://`. | The app's network settings still allow plain HTTP (section 10) |
| Phone to phone, Nearby | Google encrypts the link [1] | AGAP accepts every connection without comparing codes, and Google calls such links insecure [2]. A stranger's device could join and read packets. |
| Phone to phone or bridge, plain Bluetooth | CRC-16, which only finds radio errors | Anyone nearby can read, copy or forge packets |
| Bridge to bridge, LoRa | Not built | The same readable packets would travel much further |
| On phones that relay | Kept in the app's private storage | The location is readable there, so a citizen's phone that relays an SOS holds a stranger's location |

An SOS also carries the phone's ID (`DEV-ANDROID-` and its Android ID), which is why it is 50 bytes and not 21. The ID stays the same, so a listener could recognise that phone again. Incident reports use the same packet, so everything here about an SOS covers them too.

## 3. What someone nearby could do

Worst first. This comes from reading the code. None of it was tried.

1. **Stop a real SOS.** A phone that receives a forged "resolved" or "cancelled" marks the SOS closed, stops passing it on, and refuses it for 96 hours. The sender's own phone also stops repeating it.
2. **Send rescuers to the wrong place** with a forged newer position.
3. **Give false hope** with a fake "help is on the way".
4. **Cause panic** with a fake public alert.
5. **Read where someone in danger is**, and recognise their phone later.

Signed replies fix 1, 3 and 4. A sealed SOS fixes 5, and its sender check exposes 2.

## 4. Design

Use reviewed libraries. Do not write our own encryption.

```mermaid
flowchart LR
    C[Citizen phone<br/>seals the SOS] --> P[Other phones<br/>cannot read it]
    P --> A[Bridge A<br/>cannot read it]
    A -- LoRa, locked link --> B[Bridge B<br/>cannot read it]
    B --> R[Responder phone<br/>opens it]
    P -- internet --> S[AGAP server<br/>opens it]
    R -. signed reply, back the same way .-> C
```

### Sealed SOS

The sender's phone locks the private details with the responders' **public key**. That key is not secret and ships inside the app. Only the matching **private key** can open them. This works with no signal and no earlier contact. Apple's Find My network uses the same idea: strangers' phones report a location that they lock to the owner's public key [3].

Method: HPKE (RFC 9180) with X25519, HKDF-SHA256 and AES-256-GCM [4].

| Bytes | Field | Every phone can read it |
| ---: | --- | --- |
| 1 | Version and packet type. Version bits `00` are free. | Yes |
| 1 | Hop count | Yes |
| 6 | Transport token | Yes |
| 2 | Time slot | Yes |
| 1 | Key number | Yes |
| 32 | One-time public key | Yes, but it reveals nothing |
| 26 | Position, accuracy, location source, emergency type, danger flag and who needs help (10), phone ID (8), sender check (8) | **No** |
| 16 | Tamper check | Yes, but it reveals nothing |
| 2 | CRC-16 | Yes |

Relaying, duplicate checks and expiry keep working, because they use only the readable part.

- **Tie the readable part to the sealed part**, so nobody can move a sealed location to another SOS. The hop count and CRC are left out, because every phone changes them.
- **Tie in the full time**, not only the 16 bits that are sent. The 16-bit clock repeats every 45.5 days, so an old recording would otherwise look new. This costs no bytes.
- **Sender check:** 8 bytes made from the phone's secret and the transport token (HMAC-SHA256). They stay the same for one SOS, so a forged new position stands out. If two packets disagree, show both positions instead of guessing. The server can also confirm which phone sent it. A phone with no account uses a random value for each SOS, so only the first check works.
- **Make a new one-time key for every packet.** There is then no counter to lose after a restart.
- **Relays keep the first packet of an SOS as well as the newest.** They cannot open either, so a forged newer packet must not push out the real one.
- **Never hold back an SOS.** If sealing fails, or the phone's public key is too old for responders to open, send the readable packet. If a responder's phone cannot open one, it shows "SOS received, location locked" and still passes it on.

### Signed replies and public alerts

- Each responder or admin phone makes its own Ed25519 signing key [5]. The server has one too, for replies sent from the website.
- The server publishes a signed list of valid signers. Phones download it with their normal sync and use it offline.
- `ACK`, `STATUS` and announcements add a signer number (2 bytes) and a signature (64 bytes). Replies grow from 13 to 79 bytes, and announcements from 21 to 87. They stay readable, because every phone must be able to check them.
- The signature covers the full time and everything in the packet except the hop count and CRC. A reply then cannot be changed, moved to another SOS, or used again later.
- A phone stops an SOS only after a valid signature. A reply from an unknown signer is passed on and shown as "not confirmed", but not obeyed. At worst, an SOS keeps travelling until it expires.

Only responders and admins can close an SOS over the mesh today. If citizens can do it later, that needs its own proof.

### Locked bridge link

- Encrypt the whole AGAP packet with AES-256-CCM. This adds 16 bytes: version, group, sender and message kind (1 each), a counter for each bridge (4) and a tamper check (8). It also protects today's readable packets on the long radio leg, before any phone is updated.
- Give each group of bridges its own random key, loaded over USB. Never ship a default key, and never clone a board that already holds one. Cloning is how many Meshtastic radios ended up with the same keys, as a 2025 advisory reports [6].
- The counter must never repeat, even after a power cut. Save it ahead in steps, and refuse old numbers.
- **Bridges never get the responders' private key.** A stolen bridge gives away only the link key, which is then changed on the others.
- A bridge passes closing messages on, but does not obey them until it can check signatures.
- Secure Boot and flash encryption help protect a stolen or altered bridge, but they permanently set fuses in the chip and cut back USB flashing [17]. Leave them off until the pilot, and try them on a spare kit first.

### Keys

| Key | Secret half is held by | Public half reaches phones | Change it |
| --- | --- | --- | --- |
| Responder reading key | The server, and approved responder and admin phones | Built into the app, updated by sync | Every 90 days, and at once if a responder phone is lost |
| Reply signing keys | One on each responder or admin phone, one on the server | In the signed list | When someone leaves or loses a phone |
| List key, which signs that list | The server. A spare is kept offline. | Both are built into the app | If it leaks, switch to the spare |
| Phone secret, for the sender check | The citizen's phone and the server | No public half | At each new sign-in |
| Bridge link key | The bridges in one group | No public half | If one is lost or stolen |

On phones, keep secret keys encrypted with a key from Android Keystore, and delete them at sign-out. Server keys belong in the hosted functions' secret store, never in the repository.

### Libraries

| Where | Candidate | Checked |
| --- | --- | --- |
| Android | Google Tink (`tink-android`) | Fully supported from API 24, which is AGAP's minimum [7] |
| Hosted API | Web Crypto | X25519 and Ed25519 work in Node 22 and are listed for Cloudflare Workers [8]. Still to try in a deployed Supabase function, where the main API runs. |
| Bridge | Mbed TLS for the link, libsodium for signatures | Both are available for the ESP32-S3 [9]. Confirm AES-CCM in the chosen ESP-IDF version. |

## 5. What it costs

**Radio time.** Longer packets take longer to send, which matters most on LoRa. Milliseconds per packet at 125 kHz, calculated with Semtech's formula (coding rate 4/5, 8-symbol preamble, explicit header, CRC on), not measured. The same formula gives the times The Things Network publishes for a 23-byte packet [10].

| Radio packet | Bytes | SF7 | SF8 | SF9 | SF10 | SF12 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| SOS today, no protection | 50 | 98 | 175 | 329 | 616 | 2,302 |
| SOS today, locked link | 66 | 123 | 216 | 390 | 739 | 2,957 |
| **Sealed SOS, locked link** | 103 | 174 | 318 | 574 | 1,026 | 4,104 |
| Reply today, no protection | 13 | 46 | 82 | 165 | 289 | 1,155 |
| **Signed reply, locked link** | 95 | 164 | 297 | 534 | 985 | 3,777 |

A protected SOS takes about 1.8 times as long to send, and a protected reply about 3.5 times. The common AS923-3 plan lists limits of 400 ms per transmission and under 1% of the time [10]. If NTC applies them to the bridge, SF8 is the slowest setting that fits a sealed SOS, and each bridge could send at most about 110 of them an hour. A 250 kHz channel halves these times but shortens the range.

**Bluetooth.** The plain Bluetooth path asks for an MTU of 64, which carries 61 bytes, and the receiving phone refuses split writes. Raise the request to at least 90. Android 14 and later already ask for 517 [11]. Nearby has room.

## 6. Trial on a computer

A short throwaway script built all three packets with made-up data, using Node 22's own crypto.

- The HPKE code gives the exact test values published in RFC 9180.
- Sizes were 87 bytes for a sealed SOS and 79 for a signed reply, or 103 and 95 with the bridge link.
- A sealed SOS still opens after a relay changes the hop count. It is refused if the token, time, key number, location or tamper check changes, or if it is replayed 45.5 days later.
- A signed reply is refused if its code changes or it is moved to another SOS.

**Not tried:** phones, the hosted server, an ESP32, real radio, speed, or battery use.

## 7. Order of work

| Step | Work | Move on when |
| --- | --- | --- |
| 1. Signed replies | Signing keys and the signer list. Responder phones and the server first send replies in both forms. Updated citizen phones then obey only signed ones. | On at least three linked phones, a forged, changed or unknown closing message never stops an SOS, and a real one does |
| 2. Locked bridge link | Part of bridge stage 1 | Wrong-key, changed and repeated radio packets are refused, also after a power cut |
| 3. Sealed SOS | New packet, reading key, and a server that opens packets uploaded by phones that cannot read them | A responder phone opens it offline, the server opens it after a relay uploads it, and relaying phones store no readable location |
| 4. Turn off the readable form | A server setting, used once few old phones remain | New SOS packets carry no readable location |
| 5. Outside review | A security specialist from outside the team checks the design and code | Findings are fixed before any real emergency use |

**Old app versions are the hard part, not the encryption.**

- Today's app refuses packet versions it does not know, so an older phone will not relay a sealed SOS. Until step 4, the sender's phone sends both forms: sealed to updated phones, readable to older ones. **Locations become private only at step 4.**
- If both forms of one SOS arrive, the sealed one wins.
- Keep the Bluetooth beacon version and the `-v2` ending of the Nearby name. Older phones ignore anything else and would stop seeing updated phones. Announce the new format another way, such as a second GATT characteristic and a new Nearby frame type.
- The server does not know which app version a phone runs. Add that first, or nobody can tell when step 4 is safe.
- Add the new packets to the protocol document and the shared test vectors. Build the server part in the hosted API (`functions/`) only, because the Go server is paused.

## 8. What encryption cannot do

- A listener can still tell that an SOS is being sent and when, read the replies, and find where the radio signal comes from.
- It cannot stop jamming or someone flooding the mesh.
- It cannot stop a false SOS. Anyone may call for help, so an unknown sender is labelled, never blocked.
- A lost responder phone can read nearby SOS packets until the reading key changes, and can sign replies until other phones sync. Phones that stay offline find out late.
- Someone who records sealed packets and later gets the reading key can open them [4]. Changing the key limits how many.
- The server and approved responders can read every SOS. Do not call this "end-to-end encrypted" without saying so.

## 9. Options not chosen

| Option | Why not |
| --- | --- |
| Bluetooth pairing | Strangers would have to pair first, and it protects one hop only. Android also warns that every app on the phone can read data from a paired device [12]. |
| One secret key in every AGAP app | Anyone could take it out of the app, and it would then open every SOS |
| Meshtastic's encryption | The default channel key is public, and normal channel encryption does not notice changed messages. The mode that does is experimental and off by default [6]. |
| Signal protocol | Made for ongoing chats between known people. An SOS is one short message to whoever is on duty. A Bluetooth mesh app that adopted Signal's library was still broken, because the flaws were in the design around it [13]. |
| A separate signing key for every SOS | Relays could reject forged positions themselves, but it adds 96 bytes. Reconsider if forged positions become a real problem. |

## 10. Small fixes found on the way

These are separate from the design and can be done at any time.

- Delete `CryptoManager.kt`. Its key is written in the code, its starting value is always zero, and nothing uses it.
- Do not count `encryptedPayload` as protection. It holds a plain text label.
- Keep the app database out of Google backups. `allowBackup` is on, and the two backup rules files are empty and not linked from the manifest. Android encrypts these backups end to end only on Android 9 or later with a screen lock [14].
- Limit plain HTTP to local test servers. `network_security_config.xml` allows it for every address.
- Remove `androidx.security:security-crypto`. The app does not use it, and Google has deprecated it [15].

## 11. Philippine rules

- The Data Privacy Act's rules list encryption of personal data "during storage and while in transit" among the technical measures to adopt where appropriate (Section 28g) [16]. An SOS holds a location and can reveal a medical emergency, so treat it as covered until a lawyer says otherwise.
- Government agencies must use the strongest encryption standard the National Privacy Commission recognises when sensitive personal data is stored, moved or opened outside government property (Section 31b) [16]. This may cover responder phones.
- NPC Circular 2023-06 also covers the security of personal data. Its official text could not be opened for this research, so include it in the legal review.
- Ask NTC whether the 400 ms and 1% limits apply, along with the questions in the [feasibility research](lora-bluetooth-mesh-research.md#6-philippine-radio-regulations-mandatory-deployment-gate).

## 12. Decisions needed

| Decision | Suggestion |
| --- | --- |
| Who keeps the spare list key | Two named people, offline |
| One reading key for all agencies, or one each | One shared key for the pilot. Today's app also sends every SOS to every agency and only hides it on screen. Each extra agency key adds 74 bytes. |
| How long to keep old reading keys | Four on responder phones, about a year. All of them on the server. |
| When to turn off the readable form | When 95% of the phones active in the last 30 days are updated |

## 13. Sources

Opened on 28 December 2026 unless noted.

1. Google, [Nearby Connections overview](https://developers.google.com/nearby/connections/overview)
2. Google, [Nearby Connections: manage connections](https://developers.google.com/nearby/connections/android/manage-connections)
3. Apple, [Find My security](https://support.apple.com/guide/security/sec6cbc80fd0/web)
4. IETF, [RFC 9180: Hybrid Public Key Encryption](https://www.rfc-editor.org/rfc/rfc9180.html)
5. IETF, [RFC 8032: Ed25519 signatures](https://www.rfc-editor.org/rfc/rfc8032.html)
6. Meshtastic, [encryption technical reference](https://meshtastic.org/docs/development/reference/encryption-technical/), [limitations](https://meshtastic.org/docs/about/overview/encryption/limitations/) and [repeated keys advisory, CVE-2025-52464](https://github.com/meshtastic/firmware/security/advisories/GHSA-gq7v-jr8c-mfr7)
7. Google, [Tink setup for Java and Android](https://developers.google.com/tink/setup/java)
8. Cloudflare, [Workers Web Crypto](https://developers.cloudflare.com/workers/runtime-apis/web-crypto/)
9. Espressif, [Mbed TLS](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-reference/protocols/mbedtls.html) and [libsodium component](https://components.espressif.com/components/espressif/libsodium)
10. The Things Network, [regional parameters for other plans](https://www.thethingsnetwork.org/docs/lorawan/regional-parameters/other/) and [airtime calculator](https://www.thethingsnetwork.org/airtime-calculator). The first does not name the Philippines. The LoRa Alliance places the country in AS923-3 (source 11 of the feasibility research).
11. Android, [Android 14 changes: GATT MTU](https://developer.android.com/about/versions/14/behavior-changes-all)
12. Android, [Bluetooth Low Energy overview](https://developer.android.com/develop/connectivity/bluetooth/ble/ble-overview)
13. Albrecht, Eikenberg and Paterson, [Breaking Bridgefy, again](https://www.usenix.org/conference/usenixsecurity22/presentation/albrecht) (abstract)
14. Android, [Auto Backup](https://developer.android.com/identity/data/autobackup)
15. Android, [AndroidX Security releases](https://developer.android.com/jetpack/androidx/releases/security) (read through search results only)
16. Official Gazette, [Implementing Rules and Regulations of Republic Act 10173](https://www.officialgazette.gov.ph/images/uploads/20160825-IRR-RA-10173-data-privacy.pdf)
17. Espressif, [Secure Boot](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/security/secure-boot-v2.html), [flash encryption](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/security/flash-encryption.html) and [eFuses](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-reference/system/efuse.html)
