# AGAP hardware plan: LoRa bridge

**Date:** 22 December 2026, with encryption added on 28 December. **Status:** draft for planning. Nothing here has been built, ordered or tested.

The bridge is a small box that carries an SOS between two groups of phones that are too far apart for Bluetooth. It speaks Bluetooth LE to AGAP phones and LoRa to another bridge. Background: [feasibility research](../docs/research/lora-bluetooth-mesh-research.md), [parts and prices](../docs/research/lora-hardware-procurement-ph.md) and [encryption research](../docs/research/mesh-encryption-research.md).

**Decision:** build with the Seeed XIAO ESP32S3 + Wio-SX1262 kit first. Order a custom PCB only after the kits pass the bench and field tests. The PCB is designed now so the firmware and pin choices carry over.

## Files

| File | What it is |
| --- | --- |
| [hardware/bridge-3d.html](hardware/bridge-3d.html) | Detailed 3D view of the kit, the custom PCB and the full link, plus a Schematic tab. Use the slider or the numbered parts list to separate every part and build it again step by step. The list order is for viewing, not a factory assembly sequence. Open it in a browser; it works offline. Part shapes and markings are illustrative. |
| [hardware/schematic/agap-bridge-rev-a.svg](hardware/schematic/agap-bridge-rev-a.svg) | Custom PCB schematic, for reading |
| [hardware/schematic/agap-bridge-rev-a.kicad_sch](hardware/schematic/agap-bridge-rev-a.kicad_sch) | The same schematic for KiCad 9 or later |
| [hardware/schematic/bom.csv](hardware/schematic/bom.csv), [netlist.csv](hardware/schematic/netlist.csv) | Parts list and every connection |
| [hardware/src/](hardware/src/) | Source. `design.py` defines the board; the files above are generated from it. |

## Stages

| Stage | Work | Move on when |
| --- | --- | --- |
| 1. Bench, two kits | Flash AGAP bridge firmware with the bridge link locked, pass the shared BLE test vectors, send SOS and ACK both ways with synthetic data | The trial criteria in the feasibility research pass, including recovery after a restart. Wrong-key, changed and repeated radio packets are refused. |
| 2. Field trial, two kits | Supervised range and power tests with approved antennas and operating conditions | Range is useful, and measured current is known |
| 3. PCB review | Close the open items below, lay out the board in KiCad, get a second person to review it | Electrical and layout checks are clean |
| 4. PCB first batch | Order 5 bare boards, assemble 2, bring them up in the order below | Both match the kits' stage 1 results |
| 5. Pilot | Enclosures, NTC clearance, responder organisation sign-off. Signed replies, sealed SOS and an outside security review come first. | Separate decision |

Skip stages 3 and 4 if the kits are good enough for the pilot. The PCB earns its cost only if battery charging, a sturdier single board or volume matters.

## Encryption

Possible, with no new parts, so the kit and the PCB stay as designed. Nothing is built yet, and anyone nearby can still read AGAP's packets. The [encryption research](../docs/research/mesh-encryption-research.md) has the design, costs and open decisions.

| Part | Built in | When |
| --- | --- | --- |
| **Signed replies:** phones obey "resolved" only from a real responder or the server | Android app and hosted API | First. It does not need the bridge. |
| **Locked bridge link:** outsiders cannot read or insert LoRa traffic | Bridge firmware | Stage 1, from the first radio test |
| **Sealed SOS:** the phones and bridges that carry an SOS cannot read it | Android app and hosted API | Before the pilot |

Even with sealed SOS built, phones also send a readable copy until most phones are updated. Until then, the location is not private.

What the bridge must do:

- **Carry sealed packets unopened.** Never put the responders' reading key on a bridge.
- **Accept longer Bluetooth packets:** at least 87 bytes, which needs an MTU of 90.
- **Use a random key for each group of bridges**, loaded over USB. Ship no default key, and never clone a board that already has one.
- **Save the message counter ahead in flash**, so it never repeats after a power cut.
- **Pass closing messages on, but do not obey them** until the bridge can check signatures.
- **Use SF7 or SF8 where the range allows.** At SF9, a sealed SOS on the locked link takes 574 ms, compared with 329 ms for today's SOS. The AS923-3 plan lists a 400 ms limit.
- **Leave Secure Boot and flash encryption off until the pilot.** They permanently set fuses in the chip and cut back USB flashing. Try them on a spare kit first, and fit the optional serial header (J3) on any PCB that will use them.

## Connections shared by both boards

| Signal | ESP32-S3 pin | Radio pin |
| --- | --- | --- |
| LORA_SCK | GPIO7 | 4 SCK |
| LORA_MISO | GPIO8 | 2 MISO |
| LORA_MOSI | GPIO9 | 3 MOSI |
| LORA_NSS | GPIO41 | 6 NSS |
| LORA_NRST | GPIO42 | 5 NRST |
| LORA_BUSY | GPIO40 | 11 BUSY |
| LORA_DIO1 | GPIO39 | 12 DIO1 |
| LORA_RF_SW | GPIO38 | 1 RF_SW |

Radio pin numbers are for the Wio-SX1262 module. The kit joins its two boards with a plug-in connector, so there is nothing to wire. I2C (GPIO5, GPIO6), the user button (GPIO21) and the status LED (GPIO48) also match the kit.

The PCB adds signals the kit lacks: battery voltage (GPIO1), charge status (GPIO2), clock interrupt (GPIO4) and USB power present (GPIO10). Firmware should treat these as optional.

Radio setup: DIO2 drives the module's transmit/receive switch, and DIO3 powers its oscillator at 1.8 V. Hold RF_SW high to receive and low to transmit, as the kit's existing Meshtastic support does.

## Custom PCB choices

| Choice | Reason |
| --- | --- |
| ESP32-S3-WROOM-1-N8 module | Same chip family as the kit, with a built-in antenna. The N8 has no PSRAM. |
| Wio-SX1262 module | Same radio as the kit. Its antenna output is an IPEX socket, so the board needs no RF trace. |
| BQ24074 charger | Runs the bridge from USB while charging, and switches to battery when USB is lost |
| 500 mA USB limit, 0.49 A charge | Safe on ordinary USB ports. The battery covers short peaks above that. |
| TLV75733 regulator, 1 A | Simple, with room for both radios. It starts to drop out as the cell nears 3.5 V. |
| DS3231 clock and coin cell, optional | Messages expire by age, so a bridge that loses all power needs the time back |
| No GPS | The SOS already carries the citizen's location. Bridge location must never replace it. |

Use a protected single-cell Li-ion pack of about 2,000 mAh. The charge timer is about 9 hours, so a much larger pack may stop before it is full. Size the pack properly once stage 2 gives real current figures.

## Layout rules

- Let the ESP32 antenna overhang the board edge. Keep copper, the battery and metal away from it.
- Keep the LoRa antenna at the opposite end, mounted on the case with an IPEX-to-SMA pigtail.
- Use four layers with an unbroken ground plane. Two layers are possible but harder to get right.
- Route USB D+ and D- as a 90 Ω differential pair, straight through the ESD part.
- Place the charger, regulator and radio capacitors beside their pins. Put thermal vias under the charger.
- Take the radio's land pattern from Seeed's KiCad library, not from the 3D view.

## Open items before ordering

- [ ] Run KiCad's electrical rule check. KiCad was not available when this was drawn; the file was checked with a script and opened in KiCanvas only.
- [ ] Assign and verify a footprint for every part. None are set yet.
- [ ] Settle RF_SW. Seeed's datasheet lists it as an external switch input, but a footnote says DIO2 alone controls the switch. Confirm on a kit.
- [ ] Measure peak current with Bluetooth and LoRa both active, on USB with no battery fitted. Keep Wi-Fi off.
- [ ] Confirm the battery pack's connector polarity. JST-PH packs are sold both ways, and this board has no reverse-polarity protection.
- [ ] Decide whether the pack has a temperature sensor. If so, replace R6 with it. R6 on its own turns off temperature protection.
- [ ] Ask NTC about the custom board. Approval for a module or kit may not cover it.
- [ ] Get PCB and assembly quotes. No PCB cost has been researched.

## First power-up

1. Check for shorts between GND and VBUS, VSYS, VBAT and 3V3.
2. Power from a current-limited 5 V supply with no battery. Expect about 4.4 V on VSYS and 3.3 V on 3V3.
3. Flash a blink program over USB. If it is not detected, hold BOOT and tap RESET.
4. **Fit the LoRa antenna**, then read the radio's registers over SPI before any transmission.
5. Connect the battery last, after checking polarity with a meter.

## Changing the design

Edit `design.py`, then run these from the repository root. The viewer build uses packages from `frontend/node_modules`.

```sh
python plan/hardware/src/generate.py
python plan/hardware/src/check.py
node plan/hardware/src/build-viewer.mjs
```

Once layout starts in KiCad, treat the KiCad project as the master and stop regenerating the schematic, or the edits will be overwritten.

## Sources

- [Wio-SX1262 module datasheet V1.1](https://files.seeedstudio.com/products/SenseCAP/Wio_SX1262/Wio-SX1262_Module_Datasheet.pdf): pins, pad drawing, supply and current
- [BQ24074 datasheet SLUS810N](https://www.ti.com/lit/gpn/bq24074): charger settings
- [Meshtastic XIAO ESP32S3 pin map](https://github.com/meshtastic/firmware/blob/master/variants/esp32s3/seeed_xiao_s3/variant.h): kit GPIO numbers
- Espressif [Secure Boot](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/security/secure-boot-v2.html), [flash encryption](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/security/flash-encryption.html) and [eFuses](https://docs.espressif.com/projects/esp-idf/en/stable/esp32s3/api-reference/system/efuse.html): limits on flashing, and why the fuses cannot be undone
- [KiCad symbol library](https://gitlab.com/kicad/libraries/kicad-symbols): pin numbers for U1, U3, U4, U5 and U6
