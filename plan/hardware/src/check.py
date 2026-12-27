"""Check the generated files: connectivity read back from the KiCad file, single-pin nets, and part overlap on the board.

This is not KiCad's own electrical rule check. Run that in KiCad before layout.
"""
import json, math, re, sys
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
data = json.loads((HERE / "design-data.json").read_text(encoding="utf-8"))
errors = []


def parse(text):
    stack = [[]]
    for m in re.finditer(r'"((?:[^"\\]|\\.)*)"|([()])|([^\s()"]+)', text):
        if m[2] == "(": stack.append([])
        elif m[2] == ")":
            done = stack.pop(); stack[-1].append(done)
        else: stack[-1].append(m[1] if m[1] is not None else m[3])
    assert len(stack) == 1, "unbalanced brackets"
    return stack[0][0]


kids = lambda e, k: [c for c in e if isinstance(c, list) and c and c[0] == k]
kid = lambda e, k: kids(e, k)[0]
sch = parse((HERE.parent / "schematic/agap-bridge-rev-a.kicad_sch").read_text(encoding="utf-8"))
key = lambda x, y: (round(float(x), 2), round(float(y), 2))

libs = {}
for s in kids(kid(sch, "lib_symbols"), "symbol"):
    libs[s[1]] = [(kid(p, "number")[1], p[1], kid(p, "at")) for u in kids(s, "symbol") for p in kids(u, "pin")]
at = defaultdict(list)
for s in kids(sch, "symbol"):
    ref = next(p[2] for p in kids(s, "property") if p[1] == "Reference")
    ox, oy = map(float, kid(s, "at")[1:3])
    for num, typ, a in libs[kid(s, "lib_id")[1]]:
        at[key(ox + float(a[1]), oy - float(a[2]))].append((ref, num, typ))
labels = {key(*kid(l, "at")[1:3]): l[1] for l in kids(sch, "global_label")}
nc = {key(*kid(l, "at")[1:3]) for l in kids(sch, "no_connect")}

nets, drivers, needs = defaultdict(set), defaultdict(list), set()
for pos, pins in at.items():
    if len(pins) > 1: errors.append(f"pins touch by accident: {pins}")
    for ref, num, typ in pins:
        if pos in labels:
            net = labels[pos]
            if typ == "power_out": drivers[net].append(f"{ref}.{num}")
            if typ == "power_in": needs.add(net)
            if not ref.startswith("#"): nets[net].add((ref, num))
        elif pos not in nc: errors.append(f"{ref}.{num} is unconnected without a no-connect mark")
for pos in list(labels) + list(nc):
    if pos not in at: errors.append(f"label or no-connect at {pos} touches no pin")
want = {k: {(r, p) for r, p, _ in v} for k, v in data["nets"].items()}
if want != dict(nets): errors.append("KiCad connectivity differs from the netlist")
for net, pins in nets.items():
    if len(pins) < 2: errors.append(f"{net} has only one pin")
for net in needs:
    if len(drivers[net]) != 1: errors.append(f"{net} has {len(drivers[net])} power drivers: {drivers[net]}")
grouped = [x for _, g in data["groups"] for x in g]
if sorted(grouped) != sorted(nets): errors.append(f"3D net groups differ: {set(grouped) ^ set(nets)}")

# Radio pin map must match the XIAO ESP32S3 + Wio-SX1262 kit (Meshtastic seeed_xiao_s3 variant).
KIT = {"LORA_SCK": 7, "LORA_MISO": 8, "LORA_MOSI": 9, "LORA_NSS": 41, "LORA_NRST": 42, "LORA_BUSY": 40, "LORA_DIO1": 39,
       "LORA_RF_SW": 38, "I2C_SDA": 5, "I2C_SCL": 6, "USER_BTN": 21, "STATUS_LED": 48}
for net, gpio in KIT.items():
    if not any(r == "U1" and name == f"IO{gpio}" for r, _, name in data["nets"][net]): errors.append(f"{net} is not on GPIO{gpio}")

# Rough outer sizes in mm, seen from above at rotation 0.
SIZE = {"wroom": (18, 25.5), "wio": (11.6, 13.2), "qfn16": (3.6, 3.6), "sot23-6": (3.4, 3), "sot23-5": (3.4, 3), "so8": (6.2, 5),
        "usbc": (9, 8), "hdr3": (7.7, 2.6), "hdr4": (10.2, 2.6), "jst2": (6, 5), "0603": (2.4, 1), "0805": (2.8, 1.5),
        "1206": (4, 1.9), "sw": (7, 5.2), "coin": (16, 13)}
boxes = []
for p in data["parts"]:
    w, h = SIZE[p["kind"]]
    x, y, rot = p["pos"]
    if rot % 180: w, h = h, w
    boxes.append((p["ref"], x - w / 2, y - h / 2, x + w / 2, y + h / 2))
boxes += [(f"hole{i}", x - 2.9, y - 2.9, x + 2.9, y + 2.9) for i, (x, y) in enumerate(data["board"]["holes"])]
for i, a in enumerate(boxes):
    if a[0] not in ("U1", "J1") and not (a[1] >= 0 and a[2] >= 0 and a[3] <= data["board"]["w"] and a[4] <= data["board"]["h"]):
        errors.append(f"{a[0]} hangs off the board")
    for b in boxes[i + 1:]:
        if a[1] < b[3] and b[1] < a[3] and a[2] < b[4] and b[2] < a[4]: errors.append(f"{a[0]} overlaps {b[0]}")

print("\n".join("FAIL " + e for e in errors) or f"OK: {len(data['parts'])} parts, {len(nets)} nets, {sum(map(len, nets.values()))} connected pins")
sys.exit(bool(errors))
