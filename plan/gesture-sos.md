# AGAP plan: shake, silent and automatic SOS

**Date:** 27 December 2026. **Status:** partly built; see Build order. Nothing here has been tested on a real phone; the tile and the five-type screen were tried on an emulator.

This plan adds four ways to start an SOS besides the joystick:

| Trigger | For | Stage |
| --- | --- | --- |
| Shake, then confirm | Open emergencies: accident, fire, medical | 1 to 4 |
| Quick settings tile | A threat from someone nearby | 5 |
| Check-in timer | The person may not be able to act at all | 6 |
| Bluetooth button | A threat nearby, with the phone in a pocket or bag | 7 |

**Shake in short:** a citizen shakes the phone hard to open an SOS alert without finding the app. The phone buzzes. They then **confirm** by swiping toward one of the five emergency types, or by shaking again if they cannot look at the screen. After 5 seconds to cancel, it sends the same SOS the joystick sends, online or over the Bluetooth mesh. A shake alone sends nothing.

**Scope:** Stages 1 to 4 change only the Android app. Silent SOS (stage 5) also touches the dispatcher screens and the BLE protocol. The timer (stage 6) needs backend work.

## Decisions

| Choice | Decision | Reason |
| --- | --- | --- |
| Gesture | Two steps: shake hard (at least 5 strong back-and-forth movements within 3 seconds), feel the buzz, then swipe a type or shake again | Shaking is simple and works without looking, but is easy to trigger by accident. The second step is what makes it safe. See Research. |
| Default | Off. The user turns it on and must pass a practice shake first | An SOS nobody meant to send costs responders time |
| Who | Signed-in citizens only | Guest mode does not send alerts. Responders and admins have other workflows. |
| Time to confirm | 15 seconds after the buzz | Long enough to take the phone out of a pocket |
| Cancel window | 5 seconds after confirming, with vibration | Same as the joystick |
| If nobody confirms | The alert closes and nothing is sent. "Send even if I don't respond" is a separate setting, off by default | Android first sent automatically after a countdown and changed that after a wave of accidental calls |
| Emergency type | One shake for all five, then a swipe picks the type. Shaking again uses a type chosen in setup (`MEDICAL` preselected) | Five different shakes would be hard to remember in a crisis and easy to confuse. A wrong type can alert the wrong agency. |
| Works when | Stage 2: app open. Stage 3: app in background or screen locked | The first is low risk and proves the gesture before the harder background work |

## Research: which gesture

Checked on 27 December 2026.

| Option | What the evidence says | Verdict |
| --- | --- | --- |
| Shake once, send after a countdown | The [DoubleFlip study](https://research.google.com/pubs/archive/37155.pdf) rejected shaking as an always-on trigger because it is often indistinguishable from ordinary movement. One [shake-SOS paper](https://www.ijert.org/safeher-a-mobile-based-women-s-safety-platform-with-real-time-sos-offline-sms-alerts-and-community-support-ijertv15is051542) admits false alarms while running and reports no measured rate. | No |
| **Shake, then swipe or shake again** | No study of this exact pair was found. It follows the lesson from Android below: a deliberate second action after the trigger. | **Use, if stage 1 confirms it** |
| Twist the wrist twice (DoubleFlip) | Best measured: 100% of deliberate gestures detected in a 20-person test, and 1 false trigger per 8 hours of phone use across 2,169 hours from 99 people. Still too many to send without a second step. One 2011 phone model; pocket use is not reported. Some Motorola phones already [open the camera](https://www.att.com/device-support/article/wireless/KM1401823/Motorola/sms:) this way. | Test beside shaking in stage 1 |
| Two chops | Some Motorola phones use it for the [flashlight](https://www.att.com/device-support/article/wireless/KM1401823/Motorola/sms:), and [one owner reports](https://community.verizon.com/t5/Motorola-Archive/Why-does-the-flahslight-keep-turning-on-on-my-Droid-Turbo-2/td-p/915781) it triggering on a motorcycle | No |
| Power button, repeated | Already Android's own Emergency SOS, so it would clash | No |
| Volume buttons in the background | Needs an accessibility service. Google Play [restricts those](https://support.google.com/googleplay/android-developer/answer/10964491) and requires a declaration. | No |
| Fall or crash detection | A different problem. Apple's version has also sent false alarms to 911. | Later, if at all |

**The lesson from Android.** Pressing power five times used to call automatically after a countdown. EENA, the European emergency number association, [reported](https://eena.org/blog/the-false-call-mystery/) about 10,000 extra false calls a week in Sweden, and a 54.6% rise at surveyed Canadian centres in May 2023 compared with May 2022. Google then [made a 3-second touch-and-hold the default](https://9to5google.com/2023/10/23/android-emergency-sos-accidental-calls-fix/) in place of the automatic call. An earlier draft of this plan had the same weakness: it sent the SOS if nobody cancelled.

**The cost of this choice.** Someone who shakes and then passes out sends nothing, unless they turned on the setting above. Setup must say this plainly.

**What is still unknown.** No trustworthy false-alarm rate for shaking was found, and nothing for jeepneys or motorcycles. Research on whether stress harms small hand movements is [mixed](https://pmc.ncbi.nlm.nih.gov/articles/PMC3963958). Only stage 1 can settle these.

## What the current code means for this

1. **The countdown** moved from `HomeViewModel` to the app-wide `SosCoordinator` on 27 December 2026, so any screen or trigger can use it.
2. **Location sharing after an SOS** moved to `CitizenSosTracker` the same day. It runs whichever screen is open. If Android refuses a start from the background, it tries again when AGAP is opened.
3. **SOS without a location** was added on 27 December 2026 and is not yet tried on phones. The SOS is sent as `UNKNOWN`, and a later position updates it. After a shake, the "location not included" message must also appear in a notification, because nobody may be looking at Home.
4. **Restarting after a reboot** was added on 27 December 2026 and is not yet tried on phones. `BootCompletedReceiver` now restarts the mesh relay for a signed-in user, and the relay repeats an open SOS. Live location tracking resumes only when AGAP is opened.
5. **The battery exemption request** could not work because the manifest lacked `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Added on 27 December 2026.
6. **`ACCESS_BACKGROUND_LOCATION` is declared but never requested,** so the app cannot assume it has it.

## Design

```text
accelerometer -> ShakeDetector -> SosCoordinator -> SendSosUseCase -> internet or BLE mesh
                                       ^    |
              joystick (HomeViewModel) -+    +-> countdown screen / notification
                                            +-> CitizenSosTelemetryService
```

| Piece | Job |
| --- | --- |
| `domain/gesture/ShakeDetector.kt` (new) | Pure Kotlin. Takes x, y, z and a timestamp, returns whether the pattern is complete. No Android imports, so it can be unit-tested like `SosCountdown`. |
| `core/sos/SosCoordinator.kt` (new, `@Singleton`) | Owns the confirm step, countdown, location lookup and sending for every trigger. Only one SOS can be pending at a time. |
| `core/sos/GestureSosService.kt` (new) | Foreground service that listens to the sensor in the background and shows the countdown notification |
| `ui/screens/sos/SosAlertActivity.kt` (new) | Shows `SosCountdownOverlay`, extended with the five-type picker, over the lock screen |
| `HomeViewModel` | Keeps its public functions but passes them to the coordinator |
| `EmergencyPreferencesManager` | Adds on/off, the type for a second shake, sensitivity, and send without a response |
| `CitizenProfileScreen` | Adds the settings row and opens setup |

### Detecting the shake

Starting values. They are guesses to be tuned in stage 1, not research findings:

- Sample at about 50 Hz. This stays below the rate that needs an extra permission.
- Remove gravity, then count a movement when acceleration passes about 20 m/s² and its direction reverses. Running with the phone in a pocket may come close to this, so test it early. Check `getMaximumRange()`, since some sensors may cut off near this level.
- Require 5 reversals in 3 seconds, each 80 to 600 ms apart. A drop is one spike, so it does not count.
- **Second shake:** count it only after the buzz and at least 1 second of calmer movement, so one long rough ride cannot do both steps.
- After a cancel or an unconfirmed alert, ignore shakes for 30 seconds.
- Offer two sensitivities, Normal and Firm. More options would be guesswork for the user.

### Choosing one of the five types

The first shake only means "I may need help". The alert screen then asks what kind, using the same directions as the joystick so there is one layout to learn:

| Swipe | Type | Agency |
| --- | --- | --- |
| Up | Medical | Medical |
| Upper right | Fire | Fire |
| Lower right | Accident | Rescue |
| Lower left | Disaster | DRRMO |
| Upper left | Crime | Police |

- **Swipe from anywhere** on the screen outside the buttons, or tap one of the five large icons. Reuse `orderEmergencyTypes` and `nearestRadialIndex` so the directions always match the joystick, including when the server's list of types changes.
- **A swipe confirms.** The 5-second cancel window starts, then the SOS is sent. Swiping again in that time corrects the type and restarts the 5 seconds, up to 30 seconds in total. **Send now** skips the wait.
- **Without looking:** shake again to confirm the type chosen in setup. Before that, each volume button press moves to the next type, with 1 to 5 short buzzes for its place in the table. Volume presses select but never confirm, since a pocket can press them. This works because the alert screen is in front; it is not background key reading.
- **No confirmation:** the alert closes after 15 seconds and a quiet notification says nothing was sent.
- **Notification only** (the full screen was blocked): there is no room for five buttons, so it shows **Choose type**, **Send Medical** (or the type from setup) and **Cancel**.

`SosCountdown` can stay as it is for the 5 seconds after confirming. The coordinator adds the waiting step before it and the way to change type.

### Showing the alert

- **App open:** show the alert and the existing countdown on any screen, not only Home.
- **Background or locked:** post a high-priority notification with the three actions above, and open `SosAlertActivity` through a full-screen intent where Android allows it. On Android 14 and later that access can be withheld, so check `canUseFullScreenIntent()` and keep the notification usable alone.
- **Vibration** always runs for a shake, even if vibration alerts are off, because it may be the only warning. No sound: the person may be hiding.

### Sending

- Use `SendSosUseCase` unchanged, so mode selection, retry and the mesh queue behave as they do now.
- Start looking for a location at the first shake, so it is ready by the time the user confirms.
- If there is no location, send the SOS marked `UNKNOWN`, tell the user it went without a location, and keep looking. A later position updates the same SOS. Never present 0,0 as a position.
- After sending, the coordinator starts `CitizenSosTelemetryService`. `HomeViewModel` must recognise that session and not start or stop it wrongly.
- Report the result in a notification, using the existing wording for received, waiting for relay and failed.

### Running in the background

- Use a separate service rather than `BleMeshService`, so a gesture fault cannot stop the relay. Declare types `location` and `specialUse`, with their permissions.
- Start it while the app is visible. That lets it read location later without "Allow all the time".
- After a reboot or forced stop, Android may refuse to start it. Show "Open AGAP to turn shake SOS back on" instead of failing silently.
- Prefer a wake-up accelerometer. On phones without one, the sensor may pause when the screen is off. Stage 1 decides whether to hold a wake lock or tell the user that shaking works only with the screen on.
- Stop the service on sign-out, role change, setting off, or loss of location or notification permission. The setting must show **Paused** and why, never just On.

## Silent SOS

Used by the tile and the Bluetooth button. It must be ready before either is released.

- **On the phone:** no alert screen, sound or countdown. One short buzz confirms sending, and the user can turn that off.
- **Notifications:** use neutral wording and no sound. Today the tracking notification says "AGAP SOS Live Tracking Active" on a high-importance channel, so silent SOS needs its own channel. Android will not let the app reliably hide it.
- **Replies:** chat and status updates arrive without sound or preview.
- **Cancelling:** only inside AGAP, after unlocking the phone.
- **Dispatchers:** the incident shows "Silent SOS: do not call or message first" wherever they can act on it, not only in the report details.
  - *Online:* the report's `description` field can carry this without an API change, but a proper field is safer than reading text.
  - *Mesh:* the 21-byte packet has one unused value, subject relation `11`. It could mean "self, silent" without making the packet longer. Check how older app versions read it, then update the protocol document, test vectors, Go and Android together. Mesh packets are not encrypted, so someone with the right tools nearby could read this mark. A [sealed SOS](../docs/research/mesh-encryption-research.md) would hide it, but is not built.
- **Limits:** a person who checks the victim's phone may still find AGAP. Have a police women's desk or domestic violence group review the design before release.

### Quick settings tile

- The user picks a neutral name and icon, and an emergency type (`CRIME` preselected).
- Tap once to arm, tap again within 5 seconds to send. The tile's look changes only slightly.
- Android lets a tile [check whether the phone is locked](https://developer.android.com/reference/android/service/quicksettings/TileService.html). Test on each phone whether it sends without unlocking, since phone makers and users can block quick settings on the lock screen. If it needs unlocking, setup must say so.

### Check-in timer

- The user sets a time, for example "home by 9:30 PM", and an optional note.
- A reminder comes 5 minutes before, then a 5-minute grace period. If they do not check in, an SOS is sent. Sending without confirmation is acceptable here because they armed it on purpose.
- **Online:** the server holds the timer and the last known location, so it still works if the phone is destroyed or taken. The hosted API has no scheduled job today and would need one, plus a new table through forward-only migrations. The Go backend already runs a repeating cleanup worker that shows the pattern.
- **Offline:** the phone runs the timer and sends over the mesh. If the phone is destroyed, nothing is sent, and the screen must say this when the timer is set.
- **No duplicates:** create the report and transport IDs when the timer is armed. Phone and server then send the same IDs and produce one incident.
- Stopping the timer needs the phone unlocked. Dispatchers see "Missed check-in", because the person may simply have forgotten.

### Bluetooth button

- A small keychain button. Hold for 2 seconds to send; a short press does nothing, so a pocket cannot set it off easily.
- Android supports [staying connected to a paired device in the background](https://developer.android.com/develop/connectivity/bluetooth/ble/background), either through its companion device feature or a `connectedDevice` service, the type the mesh relay already uses.
- The button must be paired and must prove who it is. Otherwise anyone could copy its signal and send false alerts.
- Show low battery and "button out of range" in the app. Never send an SOS just because the button disconnected.
- Try a ready-made button first. A custom one belongs in the hardware plan, not here.

## Worst cases

**The hardest case:** after a typhoon or earthquake, someone is trapped, hurt and cannot move. There is no signal, the battery is at 10%, and no other AGAP phone is near.

| Step | What should happen | Today |
| --- | --- | --- |
| Start the SOS | Shake may be impossible. A Bluetooth button within reach may still work. An armed timer needs no action. | Joystick only |
| Find the location | Use the last good position, marked as old | Works, if the phone has ever had one |
| Keep calling for help | Keep the SOS alive until it is delivered or cancelled | Added 27 December 2026, not yet tried on phones: the last position is repeated every 30 minutes for up to 72 hours. It continues after a phone restart, once the phone has been unlocked. |
| Save battery | After sending, slow down location checks and scanning while the person is still | **Gap:** high-accuracy location is requested every 5 seconds |
| Be found up close | Rescuers follow Bluetooth signal strength; the phone flashes or sounds on request, except for a silent SOS | Not built |
| No other phone nearby | Nothing can be delivered. The app must say "Not delivered yet", never "Sent" | Wording needs checking |

Before that change, the mesh copy expired after 2 hours unless the person moved. Confirm the fix with two real phones before relying on it.

| Other case | Best trigger | What still fails |
| --- | --- | --- |
| Attacker is watching | Tile or Bluetooth button | A thorough search of the phone |
| Phone taken or smashed | Timer held by the server | No help if it was offline when armed |
| Unconscious after a fall or crash | Timer; later, crash check | Shake and tile are useless |
| Network overloaded in a disaster | Mesh relay | Needs other AGAP phones or a LoRa bridge |
| Indoors, no GPS | Wi-Fi and cell location, last position | Could be the wrong floor or building |
| Phone is wet or screen is broken | Shake, then shake again | Phone must still be running |
| Battery is about to die | Send one last position at 5% during an active SOS | Nothing after shutdown |
| Notifications or location switched off | Setup check, and Paused with the reason | User may ignore the warning |

AGAP cannot promise delivery in the hardest case. The app and training material should say so.

## Phone sensors

**Rule:** a sensor may open an alert or add detail for dispatchers. It never sends an SOS alone, unless the user has turned on "Send even if I don't respond".

| Sensor | Possible use | Verdict |
| --- | --- | --- |
| Accelerometer | Shake; hard impact; whether the person is moving | **Use now.** Nearly every phone has one. |
| GPS, Wi-Fi and cell location | Position, and speed before a crash | **Use now.** Already in the app. |
| Bluetooth radio | Mesh, button, finding someone up close by signal strength | **Use now.** Signal strength gives only a rough distance. |
| Battery level | Last position before shutdown, power saving | **Use now.** No permission needed. |
| Vibration, flashlight, speaker | Quiet confirmation; helping rescuers find the person | **Use now**, but never light or sound for a silent SOS |
| Proximity and light | Guess that the phone is in a pocket, to ignore false shakes | **Test in stage 1.** Can be wrong in a dark room. |
| Gyroscope | Tell a wrist twist from a shake | **Test in stage 1.** Cheaper phones may lack it. |
| Significant motion | Low-power sign that the person started moving | Try for power saving |
| Barometer | Rough floor or height change | Later. Many phones lack it, and weather changes the reading. |
| Compass, with accelerometer and gyroscope | Arrow on the responder's phone that points to the person | **Use**, see Direction. Metal and rubble disturb it, so hide the arrow when it is unreliable. Of little value on the victim's phone, which may be sideways in a pocket. |
| Step counter | Shows the person is walking | Later. Needs an extra permission. |
| Microphone | Crash sound, calling for help, whistle | No for now. Privacy, battery and permission cost are high. |
| Camera | Photo evidence | Only when the user chooses. Never in secret. |
| Heart rate (watch) | Medical signs | No. Needs a watch and medical-grade care. |

**Crash or fall check, possible later:** a hard impact, then no movement, opens "Are you OK?" for 60 seconds. Google's Pixel phones [combine accelerometer, location and microphone](https://store.google.com/us/magazine/car-crash-detection) and use a 60-second timer. A [2022 review of phone fall detection](https://www.frontiersin.org/articles/10.3389/fpubh.2022.996021/full) found little real-world testing. Nothing was found on motorcycles, which matter most here. Record data in stage 1, but do not promise this feature.

**Not possible:** a phone cannot reliably detect fire, flood or an attack by itself. A single phone also should not claim an earthquake, since many ordinary movements look alike.

## Direction

**Responder arrow:** points toward the person as the responder turns, with the distance and the age of the position.

- Use Android's rotation vector sensor, or compass plus accelerometer on phones without a gyroscope. Correct for tilt, screen rotation and true north.
- Ask for recalibration when accuracy is low. Hide the arrow when either position is missing, or when the two are closer than the GPS error.
- Run the sensors only while the screen is open.
- Done when it points correctly at known landmarks on at least 3 phones.

**"Moving northeast" label:** comes from the last few positions of an open SOS, not from the compass. Only the newest position is stored today, so earlier ones must be kept too. Show it only when the movement is clearly larger than the GPS error, with its age, and remove it when old. Mesh positions are at least a minute apart, so this is a recent direction, not live tracking. The packet format does not change.

**Path without GPS**, from steps and compass: an experiment for later. It must never replace the last real position.

## Stages

### Build order

1. SOS without a location: the button works without permission or GPS, and a later position updates the same SOS. **In the code; needs a check on phones.**
2. `SosCoordinator`, with the joystick moved onto it (from stage 2). **In the code; needs a check on phones.** Not included yet: correcting the type during the 5 seconds. Cancel and choose again instead.
3. Simple quick settings tile, **not silent**: it opens the five-type screen. **In the code; needs a check on phones.** A locked phone asks to be unlocked first. The screen waits 30 seconds instead of 15, because the app may still have to start.
4. Stage 1, then the rest of stage 2. **`ShakeDetector` and the debug recorder are in the code.** Next: record on at least 3 phones. Shake is not connected to an SOS until those recordings meet the targets. The recorder cannot measure screen-off delivery or battery use yet.
5. Stages 3 and 4.
6. Stage 5: silent SOS and silent tile.
7. Stage 6, then stage 7. **The server half of the check-in timer is in the code, not deployed;** see `docs/features/check-in-timer.md`. The phone half and the "Missed check-in" label in the dispatcher list and map are **in the code; they need a check on phones.**

The two Direction features are separate. **Both are in the code;** the arrow still has to be checked against landmarks on at least 3 phones.

| Stage | Work | Move on when |
| --- | --- | --- |
| 1. Sensor trial | `ShakeDetector`, unit tests, and a debug-only recorder. Compare shaking with the double wrist twist on the same recordings: deliberate gestures, walking, running, stairs, jeepney and motorcycle rides, drops, and a phone in a bag. Measure screen-off delivery and battery on at least 3 phones from different makers. | The targets below are met on recorded data, and the screen-off approach is chosen |
| 2. App open | `SosCoordinator`, move the joystick onto it, setting, setup with practice shake, swipe and second shake, alert with the five-type picker on every screen | Joystick behaviour is unchanged and its tests pass |
| 3. Background and locked | `GestureSosService`, notification actions, lock-screen countdown, volume-button type picking, tracking start, the manifest fix from item 5 | The phone checks below pass |
| 4. Shake pilot | Release with the setting off by default and a few volunteers, using a test account or test backend | One week meets the false-alarm target |
| 5. Silent SOS and tile | Dispatcher warning first, then quiet notifications, the mesh mark, and the tile | Dispatchers see the warning online and by relay, and an outside safety group has reviewed it |
| 6. Check-in timer | Phone timer, then the server timer, for both hosted and Go backends | One missed check-in makes exactly one incident, including with the phone switched off |
| 7. Bluetooth button | Trial with a ready-made button, then pairing and battery status | Works from a pocket with the screen locked for a full day, and a copied signal is rejected |

**Before all of these:** confirm on phones that an open SOS from someone still is heard after more than 2 hours, as described in Worst cases.

Stage 2 can ship alone. Stages 5, 6 and 7 need the `SosCoordinator` from stage 2, but not the shake itself. Stage 3 has the most Android risk; stage 5 has the most risk to people if done badly.

### Targets

These are proposed values, to be agreed before stage 1:

- At least 95% of deliberate shakes detected within two attempts.
- At least 95% of type picks correct on the first swipe, tested with all five types.
- No more than 1 false alert screen per user per week, and no false SOS sent in the pilot.
- No more than 3% extra battery use per day.

## Tests

**Unit (JVM):** shake patterns, single drop, slow swinging, timing limits, cooldown, and replayed recordings from stage 1. For the coordinator: cancel, send now, timeout, double trigger from shake and joystick, each of the five types, no confirmation, second shake, second shake without a pause, changed pick, the 30-second limit, send without a response on and off, missing location, and signed out mid-countdown. Keep `SosCountdownTest` and `CitizenOwnedSosTest` passing.

**UI (`offlineDebug`):** setup cannot finish without a practice shake, the practice shake sends nothing, and the setting shows Paused when a permission is missing.

**On a phone, against a test backend:**

- Screen on, off and locked; app open, in background and swiped away
- Online, offline with a relay phone nearby, and each transmission mode
- Android 7, 12, 14 and 16, with battery saver on
- Notifications denied, location denied, full-screen access denied
- Reboot, app update, sign-out
- Each of the five types arrives with the right type, both online and through a relay phone
- Exactly one incident is created per confirmed alert, and none for an unconfirmed one

**Silent, timer and button:**

- Tile on a locked and unlocked phone; a single tap sends nothing
- No sound, bright screen or revealing text at any point in a silent SOS, including replies
- Timer: checked in, missed, phone off, offline, restarted, and signal returning after the phone already sent
- Button: short press, long press, out of range, flat battery, and a second device copying it
- Still and offline for more than 2 hours: a relay phone arriving later still receives the SOS

**Repository checks:** `:app:testDebugUnitTest :app:verifyDesignSystem :app:assembleDebug`, plus `HomeUiTest` on a device. Stages 5 and 6 also need the hosted API, Go and frontend checks in `AGENTS.md`.

## Risks

| Risk | Response |
| --- | --- |
| False SOS from a pocket or a rough ride | Off by default, a shake alone sends nothing, a pause is required before the second shake, stage 1 recordings, pilot gate |
| Person shakes, then cannot confirm | "Send even if I don't respond" for users who accept more false alarms. Setup explains the trade-off. |
| Second shake sends the wrong type | The user chooses that type in setup. Whether dispatchers should see this is an open question below. |
| Phone maker stops the service | Show Paused, explain battery settings, never promise it always works |
| User trusts it and it fails | Setup says it is a backup to the joystick and to calling 911 |
| Someone else cancels it | Accepted for now. Requiring an unlock would also block honest cancels. |
| Silent SOS exposes the person | Dispatcher warning ships first, neutral wording, outside review, honest limits in setup |
| Forgotten check-ins flood dispatchers | Reminder and grace period, and a "Missed check-in" label |
| Shaking is hard for some users | The joystick stays. Shake is an addition, not a replacement. |

## Before starting

- `HomeViewModel`, `SendSosUseCase`, `LocationRepository` and `CitizenSosTelemetryService` have uncommitted location changes. Commit those first, since stage 2 edits the same code.
- Decide whether dispatchers should see that an SOS came from a shake, and that its type came from setup and was not picked at the time. This plan leaves it out because it would need an API change, and possibly a packet change.
- If AGAP goes on Google Play, the `specialUse` service and full-screen access need a declaration and review. Direct APK releases do not go through that review.
