"""AGAP LoRa bridge, custom PCB rev A: the single source for the schematic, BOM, netlist and 3D view.

Edit this file, then run generate.py. Schematic positions are in 2.54 mm grid units.
PCB positions are in mm from the board's top-left corner, x right, y down.
"""

BOARD = {"w": 70, "h": 45, "t": 1.6, "holes": [[3.5, 3.5], [66.5, 3.5], [3.5, 41.5], [66.5, 41.5]]}
SHEET = (420, 297)  # A3 landscape

# title, x, y, w, h in grid units
BLOCKS = [
    ("1  USB-C input and ESD", 4, 5, 46, 33),
    ("2  Li-ion charger and power path", 52, 5, 60, 33),
    ("3  3.3 V regulator", 114, 5, 47, 33),
    ("4  ESP32-S3 controller (BLE)", 4, 40, 58, 58),
    ("5  SX1262 LoRa radio", 64, 40, 48, 30),
    ("6  Real-time clock and display header (optional)", 114, 40, 47, 40),
    ("7  Buttons, status LED and debug UART", 64, 72, 48, 26),
]

COMPONENTS = []


def add(ref, value, mpn, desc, kind, at, pcb, left=(), right=(), two=None, w=12, dnp=False, note=""):
    """left/right: (number, name, net, type). two: (net at pin 1/top, net at pin 2/bottom)."""
    pins = [dict(num=n, name=m, net=t, type=y, side="L", row=i) for i, (n, m, t, y) in enumerate(left) if n]
    pins += [dict(num=n, name=m, net=t, type=y, side="R", row=i) for i, (n, m, t, y) in enumerate(right) if n]
    if two:
        pins = [dict(num="1", name="1", net=two[0], type="passive", side="T", row=0),
                dict(num="2", name="2", net=two[1], type="passive", side="B", row=0)]
    COMPONENTS.append(dict(ref=ref, value=value, mpn=mpn, desc=desc, kind=kind, at=at, pcb=pcb, pins=pins,
                           w=w, rows=max(len(left), len(right)), dnp=dnp, note=note))


P, I, O, B, PI, PO = "passive", "input", "output", "bidirectional", "power_in", "power_out"
OC = "open_collector"
NC = None
GAP = (None, None, None, None)

# ---- 1 USB-C -----------------------------------------------------------------
add("J1", "USB-C 2.0", "GCT USB4105-GF-A", "USB-C receptacle, 16-pin, USB 2.0", "usbc", (8, 13), (30, 41.2, 0),
    right=[("A4", "VBUS", "VBUS_USB", P), ("A9", "VBUS", "VBUS_USB", P), ("B4", "VBUS", "VBUS_USB", P),
           ("B9", "VBUS", "VBUS_USB", P), ("A5", "CC1", "USB_CC1", B), ("B5", "CC2", "USB_CC2", B),
           ("A7", "D-", "USB_CONN_DN", B), ("B7", "D-", "USB_CONN_DN", B), ("A6", "D+", "USB_CONN_DP", B),
           ("B6", "D+", "USB_CONN_DP", B), ("A8", "SBU1", NC, B), ("B8", "SBU2", NC, B),
           ("A1", "GND", "GND", P), ("A12", "GND", "GND", P), ("B1", "GND", "GND", P), ("B12", "GND", "GND", P),
           ("SH", "SHIELD", "GND", P)], w=8, note="Power input and native USB flashing/logging.")
add("U3", "USBLC6-2SC6", "ST USBLC6-2SC6", "USB ESD protection, SOT-23-6", "sot23-6", (32, 13), (30, 33.5, 0),
    left=[("1", "I/O1", "USB_CONN_DP", P), ("2", "GND", "GND", P), ("3", "I/O2", "USB_CONN_DN", P)],
    right=[("6", "I/O1", "USB_DP", P), ("5", "VBUS", "VBUS", P), ("4", "I/O2", "USB_DN", P)], w=7,
    note="Data lines pass straight through the part: 1 to 6 and 3 to 4 are joined inside it.")
add("F1", "1 A hold", "1206 resettable fuse, 6 V or higher", "Resettable input fuse", "1206", (28, 24), (38.2, 38.5, 90),
    two=("VBUS_USB", "VBUS"))
add("R1", "5.1k", "0603 1%", "CC1 sink resistor", "0603", (35, 24), (24, 35, 90), two=("USB_CC1", "GND"))
add("R2", "5.1k", "0603 1%", "CC2 sink resistor", "0603", (42, 24), (26, 35, 90), two=("USB_CC2", "GND"),
    note="Separate 5.1k resistors on CC1 and CC2, or USB-C to USB-C cables will not supply power.")

# ---- 2 charger ---------------------------------------------------------------
add("U4", "BQ24074RGT", "TI BQ24074RGTR", "Li-ion charger with power path, QFN-16", "qfn16", (68, 13), (43, 31, 0),
    left=[("13", "IN", "VBUS", PI), ("6", "EN1", "VSYS", I), ("5", "EN2", "GND", I), ("4", "~CE", "GND", I),
          ("16", "ISET", "CHG_ISET", P), ("12", "ILIM", "CHG_ILIM", P), ("14", "TMR", "CHG_TMR", I),
          ("15", "ITERM", NC, I)],
    right=[("10", "OUT", "VSYS", PO), ("11", "OUT", "VSYS", P), ("2", "BAT", "VBAT", P), ("3", "BAT", "VBAT", P),
           ("1", "TS", "CHG_TS", P), ("9", "~CHG", "CHG_STAT", OC), ("7", "~PGOOD", "USB_PGOOD", OC),
           ("8", "VSS", "GND", PI), ("17", "EP", "GND", P)], w=9,
    note="EN1 high and EN2 low selects the 500 mA USB input limit. ITERM open uses the default 10% termination.")
add("J2", "Li-ion 1S", "JST B2B-PH-K-S", "Battery connector, JST-PH 2-pin", "jst2", (100, 13), (56, 40.5, 0),
    left=[("1", "BAT+", "VBAT", P), ("2", "BAT-", "GND", P)], w=7,
    note="Pack polarity is not standardised. Check it with a meter before the first connection.")
for ref, val, desc, x, two, pcb in [
    ("C1", "4.7uF 25V", "Charger input capacitor", 56, ("VBUS", "GND"), (38.2, 33, 90)),
    ("C2", "10uF 10V", "Battery capacitor", 63, ("VBAT", "GND"), (47.5, 33.5, 90)),
    ("C3", "10uF 10V", "System rail capacitor", 70, ("VSYS", "GND"), (47.5, 29.5, 90)),
    ("R3", "1.8k 1%", "Charge current: 890/1800 = 0.49 A", 77, ("CHG_ISET", "GND"), (40, 27, 0)),
    ("R4", "3.09k 1%", "Input limit if EN2 is ever set high: 1550/3090 = 0.50 A", 84, ("CHG_ILIM", "GND"), (43.5, 36, 0)),
    ("R5", "68k 1%", "Charge timer: about 9 h", 91, ("CHG_TMR", "GND"), (43, 27, 0)),
    ("R6", "10k 1%", "Fixed TS resistor; remove if the pack has an NTC", 98, ("CHG_TS", "GND"), (40.5, 36, 0)),
    ("R7", "100k", "Charge status pull-up", 104, ("3V3", "CHG_STAT"), (46, 27, 0)),
    ("R8", "100k", "USB-present pull-up", 109, ("3V3", "USB_PGOOD"), (49, 27, 0)),
]:
    add(ref, val, "0805 X5R/X7R" if ref[0] == "C" else "0603", desc, "0805" if ref[0] == "C" else "0603", (x, 31), pcb, two=two)

# ---- 3 regulator -------------------------------------------------------------
add("U5", "TLV75733PDBV", "TI TLV75733PDBVR", "3.3 V 1 A regulator, SOT-23-5", "sot23-5", (131, 13), (53, 32.5, 0),
    left=[("1", "IN", "VSYS", PI), ("3", "EN", "VSYS", I), ("2", "GND", "GND", PI)],
    right=[("5", "OUT", "3V3", PO), ("4", "NC", NC, "no_connect")], w=8)
add("C4", "10uF 10V", "0805 X5R/X7R", "Regulator input capacitor", "0805", (119, 31), (50, 32.5, 90), two=("VSYS", "GND"))
add("C5", "10uF 10V", "0805 X5R/X7R", "Regulator output capacitor", "0805", (126, 31), (56.2, 32.5, 90), two=("3V3", "GND"))
add("R11", "220k 1%", "0603", "Battery sense divider, top", "0603", (137, 24), (22, 29, 0), two=("VBAT", "VBAT_SENSE"))
add("R12", "220k 1%", "0603", "Battery sense divider, bottom", "0603", (144, 31), (22, 31, 0), two=("VBAT_SENSE", "GND"))
add("C12", "100nF", "0603 X7R", "Battery sense filter", "0603", (151, 31), (22, 27, 0), two=("VBAT_SENSE", "GND"))

# ---- 4 controller ------------------------------------------------------------
# Pin order and numbers follow the ESP32-S3-WROOM-1 module (KiCad RF_Module library).
_net = {"IO0": "BOOT", "IO1": "VBAT_SENSE", "IO2": "CHG_STAT", "IO4": "RTC_INT", "IO5": "I2C_SDA", "IO6": "I2C_SCL",
        "IO7": "LORA_SCK", "IO8": "LORA_MISO", "IO9": "LORA_MOSI", "IO10": "USB_PGOOD", "IO21": "USER_BTN",
        "IO38": "LORA_RF_SW", "IO39": "LORA_DIO1", "IO40": "LORA_BUSY", "IO41": "LORA_NSS", "IO42": "LORA_NRST",
        "IO48": "STATUS_LED", "USB_D-": "USB_DN", "USB_D+": "USB_DP", "TXD0": "UART_TX", "RXD0": "UART_RX",
        "EN": "ESP_EN", "3V3": "3V3", "GND": "GND"}
ESP_PINS = ("GND 3V3 EN IO4 IO5 IO6 IO7 IO15 IO16 IO17 IO18 IO8 USB_D- USB_D+ IO3 IO46 IO9 IO10 IO11 IO12 IO13 IO14 "
            "IO21 IO47 IO48 IO45 IO0 IO35 IO36 IO37 IO38 IO39 IO40 IO41 IO42 RXD0 TXD0 IO2 IO1 GND GND").split()
_esp = [(str(i + 1), n, _net.get(n), {"GND": PI, "3V3": PI, "EN": I}.get(n, B)) for i, n in enumerate(ESP_PINS)]
add("U1", "ESP32-S3-WROOM-1-N8", "Espressif ESP32-S3-WROOM-1-N8", "Bluetooth LE controller module, 8 MB flash, no PSRAM",
    "wroom", (24, 50), (6.75, 18, 90), left=_esp[:21], right=_esp[21:], w=14,
    note="LoRa pins match the XIAO ESP32S3 + Wio-SX1262 kit, so one firmware pin map covers both boards.")
for ref, val, desc, x, two, pcb, k in [
    ("R9", "10k", "Reset pull-up", 9, ("3V3", "ESP_EN"), (4, 30, 0), "0603"),
    ("C8", "1uF", "Reset delay", 16, ("ESP_EN", "GND"), (4, 32, 0), "0603"),
    ("R10", "10k", "Boot strap pull-up", 23, ("3V3", "BOOT"), (15.5, 30, 0), "0603"),
    ("C6", "22uF 10V", "Controller bulk capacitor", 30, ("3V3", "GND"), (8, 30, 0), "0805"),
    ("C7", "100nF", "Controller bypass", 37, ("3V3", "GND"), (12, 30, 0), "0603"),
]:
    add(ref, val, k + (" X5R/X7R" if ref[0] == "C" else ""), desc, k, (x + 5, 86), pcb, two=two)

# ---- 5 radio -----------------------------------------------------------------
add("U2", "Wio-SX1262", "Seeed 114993390", "SX1262 LoRa module, 862-930 MHz, IPEX output", "wio", (82, 48), (59.5, 13.6, 0),
    left=[("1", "RF_SW", "LORA_RF_SW", I), ("2", "MISO", "LORA_MISO", O), ("3", "MOSI", "LORA_MOSI", I),
          ("4", "SCK", "LORA_SCK", I), ("5", "NRST", "LORA_NRST", I), ("6", "NSS", "LORA_NSS", I),
          ("7", "GND", "GND", PI), ("8", "VCC", "3V3", PI)],
    right=[("12", "DIO1", "LORA_DIO1", O), ("11", "BUSY", "LORA_BUSY", O), ("10", "GND", "GND", P), ("9", "ANT", NC, P)],
    w=9, note="Antenna leaves through the module's own IPEX socket. Pad 9 is not connected on the standard part.")
for ref, val, desc, x, two, pcb, k in [
    ("C9", "10uF 10V", "Radio bulk capacitor", 74, ("3V3", "GND"), (66.5, 22, 90), "0805"),
    ("C10", "100nF", "Radio bypass", 83, ("3V3", "GND"), (64, 22, 90), "0603"),
    ("R17", "10k", "Keeps the radio deselected during boot", 92, ("3V3", "LORA_NSS"), (61.5, 22, 90), "0603"),
]:
    add(ref, val, k + (" X5R/X7R" if ref[0] == "C" else ""), desc, k, (x, 63), pcb, two=two)

# ---- 6 clock -----------------------------------------------------------------
add("U6", "DS3231MZ", "Analog Devices DS3231MZ+", "Battery-backed real-time clock, SO-8", "so8", (125, 49), (28, 14, 0),
    left=[("2", "VCC", "3V3", PI), ("6", "VBAT", "RTC_VBAT", PI), ("7", "SDA", "I2C_SDA", B), ("8", "SCL", "I2C_SCL", I)],
    right=[("3", "~INT/SQW", "RTC_INT", OC), ("1", "32KHZ", NC, OC), ("4", "~RST", NC, B), ("5", "GND", "GND", PI)],
    w=9, dnp=True, note="Keeps time through a full power loss so message expiry still works. Optional.")
add("J4", "I2C / OLED", "1x4 header, 2.54 mm", "Optional 0.96 in OLED or sensor header", "hdr4", (148, 49), (30, 4, 0),
    left=[("1", "GND", "GND", P), ("2", "3V3", "3V3", P), ("3", "SCL", "I2C_SCL", P), ("4", "SDA", "I2C_SDA", P)], w=7, dnp=True)
for ref, val, desc, x, two, pcb, k, d in [
    ("BT1", "CR1220", "Clock backup cell holder", 118, ("RTC_VBAT", "GND"), (42, 15, 0), "coin", True),
    ("C11", "100nF", "Clock bypass", 125, ("3V3", "GND"), (28, 18.5, 0), "0603", True),
    ("R14", "4.7k", "I2C SDA pull-up", 132, ("3V3", "I2C_SDA"), (24, 21, 90), "0603", False),
    ("R15", "4.7k", "I2C SCL pull-up", 139, ("3V3", "I2C_SCL"), (26, 21, 90), "0603", False),
    ("R16", "10k", "Clock interrupt pull-up", 146, ("3V3", "RTC_INT"), (28, 21, 90), "0603", False),
]:
    add(ref, val, "SMD holder for CR1220" if k == "coin" else k + (" X7R" if ref[0] == "C" else ""), desc, k, (x, 68), pcb, two=two, dnp=d)

# ---- 7 controls --------------------------------------------------------------
for ref, val, desc, x, two, pcb, k in [
    ("SW1", "RESET", "Reset button", 69, ("ESP_EN", "GND"), (10.5, 39.5, 0), "sw"),
    ("SW2", "BOOT", "Hold while resetting to flash", 77, ("BOOT", "GND"), (18.5, 39.5, 0), "sw"),
    ("SW3", "USER", "User button, same GPIO as the kit", 85, ("USER_BTN", "GND"), (61, 28, 0), "sw"),
    ("R18", "10k", "User button pull-up", 93, ("3V3", "USER_BTN"), (55.5, 25, 90), "0603"),
    ("R13", "1k", "LED current limit", 101, ("STATUS_LED", "LED_A"), (38, 4, 0), "0603"),
    ("D1", "Green", "Status LED", 108, ("LED_A", "GND"), (41, 4, 0), "0603"),
]:
    add(ref, val, {"sw": "5.1 x 5.1 mm SMD tactile", "0603": "0603"}[k], desc, k, (x, 81), pcb, two=two)
add("J3", "UART", "1x3 header, 2.54 mm", "Debug serial header, 3.3 V logic", "hdr3", (80, 92), (49, 4, 0),
    left=[("1", "GND", "GND", P), ("2", "TX", "UART_TX", P), ("3", "RX", "UART_RX", P)], w=7, dnp=True)

# Nets driven through passive parts, so KiCad's rule check needs a power flag on them.
POWER_FLAGS = ["GND", "VBUS", "RTC_VBAT"]

NET_GROUPS = [
    ("LoRa radio", ["LORA_SCK", "LORA_MISO", "LORA_MOSI", "LORA_NSS", "LORA_NRST", "LORA_BUSY", "LORA_DIO1", "LORA_RF_SW"]),
    ("Power", ["VBUS_USB", "VBUS", "VBAT", "VSYS", "3V3", "GND"]),
    ("USB", ["USB_CONN_DP", "USB_CONN_DN", "USB_DP", "USB_DN", "USB_CC1", "USB_CC2"]),
    ("Charger", ["CHG_ISET", "CHG_ILIM", "CHG_TMR", "CHG_TS", "CHG_STAT", "USB_PGOOD", "VBAT_SENSE"]),
    ("Clock and I2C", ["I2C_SDA", "I2C_SCL", "RTC_INT", "RTC_VBAT"]),
    ("Controls and debug", ["ESP_EN", "BOOT", "USER_BTN", "STATUS_LED", "LED_A", "UART_TX", "UART_RX"]),
]
