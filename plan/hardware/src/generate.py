"""Generate the schematic (KiCad + SVG), BOM, netlist and 3D data from design.py. Standard library only."""
import csv, json, math, uuid
from html import escape
from pathlib import Path
from design import BLOCKS, BOARD, COMPONENTS, NET_GROUPS, POWER_FLAGS, SHEET

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "schematic"
G = 2.54
STUB = 2 * G
NAME = "agap-bridge-rev-a"
uid = lambda s: str(uuid.uuid5(uuid.NAMESPACE_URL, "agap/" + s))
n = lambda v: f"{round(v, 4):g}"


def geometry(c):
    """Sheet-space body box and pin connection points for a component."""
    x, y = c["at"][0] * G, c["at"][1] * G
    if c["pins"][0]["side"] == "T":
        body = (x - 1.27, y - G, x + 1.27, y + G)
    else:
        body = (x, y - G, x + c["w"] * G, y + c["rows"] * G)
    for p in c["pins"]:
        row = y + p["row"] * G
        p["xy"] = {"L": (body[0] - STUB, row), "R": (body[2] + STUB, row),
                   "T": (x, body[1] - G), "B": (x, body[3] + G)}[p["side"]]
    return body


# ---------------------------------------------------------------- 3D pad positions
def pads(c, local=False):
    k = c["kind"]
    row = lambda i, count, pitch: (i - (count - 1) / 2) * pitch
    if k == "wroom":
        q = {}
        for i in range(14): q[i + 1] = (-8.75, -5.26 + 1.27 * i)
        for i in range(12): q[i + 15] = (row(i, 12, 1.27), 12.5)
        for i in range(14): q[i + 27] = (8.75, 11.25 - 1.27 * i)
        q[41] = (-1.5, 2.46)
    elif k == "wio":
        q = {i + 1: (-4.47 + 1.27 * i, 5.5) for i in range(8)}
        q.update({12 - i: (-3.2 + 1.27 * i, -5.5) for i in range(4)})
    elif k == "qfn16":
        q = {}
        for i in range(4):
            q[1 + i], q[5 + i] = (-1.45, row(i, 4, .5)), (row(i, 4, .5), 1.45)
            q[9 + i], q[13 + i] = (1.45, -row(i, 4, .5)), (-row(i, 4, .5), -1.45)
        q[17] = (0, 0)
    elif k == "sot23-6":
        q = {1: (-1.15, -.95), 2: (-1.15, 0), 3: (-1.15, .95), 4: (1.15, .95), 5: (1.15, 0), 6: (1.15, -.95)}
    elif k == "sot23-5":
        q = {1: (-1.15, -.95), 2: (-1.15, 0), 3: (-1.15, .95), 4: (1.15, .95), 5: (1.15, -.95)}
    elif k == "so8":
        q = {i + 1: (-2.6, row(i, 4, 1.27)) for i in range(4)}
        q.update({8 - i: (2.6, row(i, 4, 1.27)) for i in range(4)})
    elif k == "usbc":
        order = ["A1", "B12", "A4", "B9", "B8", "A5", "B7", "A6", "A7", "B6", "A8", "B5", "B4", "A9", "B1", "A12"]
        xs = [-3.35, -3.05, -2.55, -2.25, -1.75, -1.25, -.75, -.25, .25, .75, 1.25, 1.75, 2.25, 2.55, 3.05, 3.35]
        q = {a: (x, -3.7) for a, x in zip(order, xs)}
        q["SH"] = (-4.3, -2.5)
    elif k in ("hdr3", "hdr4", "jst2"):
        m = int(k[-1])
        q = {i + 1: (row(i, m, 2.0 if k == "jst2" else 2.54), 0) for i in range(m)}
    else:
        d = {"0603": .8, "0805": .95, "1206": 1.5, "sw": 3.1, "coin": 7.3}[k]
        q = {1: (-d, 0), 2: (d, 0)}
    x, y, rot = (0, 0, 0) if local else c["pcb"]
    a = math.radians(rot)  # counter-clockwise seen from above
    return {str(p): [round(x + u * math.cos(a) + v * math.sin(a), 3), round(y - u * math.sin(a) + v * math.cos(a), 3)]
            for p, (u, v) in q.items()}


# ---------------------------------------------------------------- KiCad
def kicad():
    root = uid("sheet")
    fx = lambda size=1.27, more="": f"(effects (font (size {size} {size})){more})"
    lib, body = [], []
    for c in COMPONENTS:
        b, (ox, oy) = geometry(c), (c["at"][0] * G, c["at"][1] * G)
        sid = f"agap:{c['ref']}_{c['value'].split()[0].replace('/', '_')}"
        short = sid.split(":")[1]
        prefix = c["ref"].rstrip("0123456789")
        two = c["pins"][0]["side"] == "T"
        t = [f'(symbol "{sid}" (pin_names (offset 1.016){" (hide yes)" if two else ""})'
             f'{" (pin_numbers (hide yes))" if two else ""} (exclude_from_sim no) (in_bom yes) (on_board yes)',
             f'(property "Reference" "{prefix}" (at 0 0 0) {fx()})',
             f'(property "Value" "{c["value"]}" (at 0 0 0) {fx()})',
             f'(property "Footprint" "" (at 0 0 0) {fx(more=" (hide yes)")})',
             f'(property "Datasheet" "" (at 0 0 0) {fx(more=" (hide yes)")})',
             f'(symbol "{short}_0_1" (rectangle (start {n(b[0]-ox)} {n(oy-b[1])}) (end {n(b[2]-ox)} {n(oy-b[3])})'
             f' (stroke (width 0.254) (type default)) (fill (type background))))', f'(symbol "{short}_1_1"']
        for p in c["pins"]:
            px, py = p["xy"]
            ang, ln = {"L": (0, STUB), "R": (180, STUB), "T": (270, G), "B": (90, G)}[p["side"]]
            nm = "~{" + p["name"][1:] + "}" if p["name"].startswith("~") else p["name"]
            t.append(f'(pin {p["type"]} line (at {n(px-ox)} {n(oy-py)} {ang}) (length {n(ln)})'
                     f' (name "{nm}" {fx()}) (number "{p["num"]}" {fx()}))')
        lib.append(" ".join(t) + "))")
        rx, ry, vy = (ox + 2, oy - 1, oy + 1) if two else (b[0], b[1] - 2.6, b[1] - .9)
        just = " (justify left)"
        body.append(f'(symbol (lib_id "{sid}") (at {n(ox)} {n(oy)} 0) (unit 1) (exclude_from_sim no) (in_bom yes) (on_board yes)'
                    f' (dnp {"yes" if c["dnp"] else "no"}) (uuid "{uid(c["ref"])}")'
                    f' (property "Reference" "{c["ref"]}" (at {n(rx)} {n(ry)} 0) {fx(more=just)})'
                    f' (property "Value" "{c["value"]}" (at {n(rx)} {n(vy)} 0) {fx(1, just)})'
                    f' (property "Footprint" "" (at {n(ox)} {n(oy)} 0) {fx(more=" (hide yes)")})'
                    f' (property "Datasheet" "" (at {n(ox)} {n(oy)} 0) {fx(more=" (hide yes)")})'
                    f' (property "MPN" "{c["mpn"]}" (at {n(ox)} {n(oy)} 0) {fx(more=" (hide yes)")})'
                    + "".join(f' (pin "{p["num"]}" (uuid "{uid(c["ref"]+"."+p["num"])}"))' for p in c["pins"])
                    + f' (instances (project "{NAME}" (path "/{root}" (reference "{c["ref"]}") (unit 1)))))')
        for p in c["pins"]:
            px, py = p["xy"]
            key = uid(f'lbl{c["ref"]}.{p["num"]}')
            if p["net"] is None:
                body.append(f'(no_connect (at {n(px)} {n(py)}) (uuid "{key}"))')
            else:
                ang, j = {"L": (180, "right"), "R": (0, "left"), "T": (90, "left"), "B": (270, "right")}[p["side"]]
                body.append(f'(global_label "{p["net"]}" (shape passive) (at {n(px)} {n(py)} {ang}) (fields_autoplaced yes)'
                            f' {fx(1, f" (justify {j})")} (uuid "{key}"))')
    lib.append(f'(symbol "agap:PWR_FLAG" (power) (pin_numbers (hide yes)) (pin_names (offset 0) (hide yes)) (exclude_from_sim no)'
               f' (in_bom no) (on_board yes) (property "Reference" "#FLG" (at 0 2 0) {fx(more=" (hide yes)")})'
               f' (property "Value" "PWR_FLAG" (at 0 3 0) {fx()}) (property "Footprint" "" (at 0 0 0) {fx(more=" (hide yes)")})'
               f' (property "Datasheet" "" (at 0 0 0) {fx(more=" (hide yes)")})'
               f' (symbol "PWR_FLAG_0_0" (pin power_out line (at 0 0 90) (length 0) (name "pwr" {fx()}) (number "1" {fx()})))'
               f' (symbol "PWR_FLAG_0_1" (polyline (pts (xy 0 0) (xy 0 1.27) (xy -1.016 1.905) (xy 0 2.54) (xy 1.016 1.905) (xy 0 1.27))'
               f' (stroke (width 0) (type default)) (fill (type none)))))')
    for i, net in enumerate(POWER_FLAGS):
        x, y = (8 + 12 * i) * G, 106 * G
        body.append(f'(symbol (lib_id "agap:PWR_FLAG") (at {n(x)} {n(y)} 0) (unit 1) (exclude_from_sim no) (in_bom no) (on_board yes) (dnp no)'
                    f' (uuid "{uid("flg"+net)}") (property "Reference" "#FLG0{i+1}" (at {n(x)} {n(y-3)} 0) {fx(more=" (hide yes)")})'
                    f' (property "Value" "PWR_FLAG" (at {n(x)} {n(y-3.5)} 0) {fx(1)}) (property "Footprint" "" (at {n(x)} {n(y)} 0) {fx(more=" (hide yes)")})'
                    f' (property "Datasheet" "" (at {n(x)} {n(y)} 0) {fx(more=" (hide yes)")}) (pin "1" (uuid "{uid("flgp"+net)}"))'
                    f' (instances (project "{NAME}" (path "/{root}" (reference "#FLG0{i+1}") (unit 1)))))')
        body.append(f'(global_label "{net}" (shape passive) (at {n(x)} {n(y)} 0) (fields_autoplaced yes) {fx(1, " (justify left)")} (uuid "{uid("flgl"+net)}"))')
    for i, (title, x, y, w, h) in enumerate(BLOCKS):
        body.append(f'(rectangle (start {n(x*G)} {n(y*G)}) (end {n((x+w)*G)} {n((y+h)*G)}) (stroke (width 0.15) (type dash)) (fill (type none)) (uuid "{uid("blk"+str(i))}"))')
        body.append(f'(text "{title}" (exclude_from_sim no) (at {n(x*G)} {n(y*G-1)} 0) {fx(1.8, " (justify left bottom)")} (uuid "{uid("blt"+str(i))}"))')
    text = (f'(kicad_sch (version 20250114) (generator "agap_generate") (generator_version "9.0") (uuid "{root}") (paper "A3")\n'
            f'(title_block (title "AGAP LoRa bridge") (date "2026-12-22") (rev "A draft") (company "AGAP") (comment 1 "Unbuilt draft. Review before ordering."))\n'
            f'(lib_symbols\n' + "\n".join(lib) + "\n)\n" + "\n".join(body)
            + '\n(sheet_instances (path "/" (page "1")))\n(embedded_fonts no)\n)\n')
    (OUT / f"{NAME}.kicad_sch").write_text(text, encoding="utf-8", newline="\n")


# ---------------------------------------------------------------- SVG
INK, MUTED, WIRE, BODY, POWER = "#1d2430", "#5d6878", "#2f6f62", "#fff8e6", "#b0432b"
RAILS = {"VBUS_USB", "VBUS", "VBAT", "VSYS", "3V3", "RTC_VBAT"}


def svg():
    s = []
    txt = lambda x, y, t, size=2, fill=INK, anchor="start", extra="": s.append(
        f'<text x="{n(x)}" y="{n(y)}" font-size="{size}" fill="{fill}" text-anchor="{anchor}" {extra}>{escape(t)}</text>')
    line = lambda a, b, c, d, col=WIRE, w=.25: s.append(f'<path d="M{n(a)} {n(b)}L{n(c)} {n(d)}" stroke="{col}" stroke-width="{w}" fill="none"/>')

    def ground(x, y):
        for i, w in enumerate((1.5, .95, .4)):
            line(x - w, y + i * .6, x + w, y + i * .6, INK, .3)

    for title, x, y, w, h in BLOCKS:
        s.append(f'<rect x="{n(x*G)}" y="{n(y*G)}" width="{n(w*G)}" height="{n(h*G)}" rx="1.5" fill="#fbfcfd" stroke="#c3ccd6" stroke-width=".3"/>')
        txt(x * G + 2, y * G + 4, title, 2.9, INK, extra='font-weight="600"')
    for c in COMPONENTS:
        b = geometry(c)
        x, y = c["at"][0] * G, c["at"][1] * G
        two = c["pins"][0]["side"] == "T"
        k = c["ref"].rstrip("0123456789")
        s.append(f'<g id="{c["ref"]}"><title>{escape(c["ref"] + ": " + c["desc"])}</title>')
        dash = ' stroke-dasharray="1 .6"' if c["dnp"] else ""
        if two:
            if k == "C":
                line(x, b[1], x, y - .5, INK, .3); line(x, y + .5, x, b[3], INK, .3)
                line(x - 1.6, y - .5, x + 1.6, y - .5, INK, .45); line(x - 1.6, y + .5, x + 1.6, y + .5, INK, .45)
            elif k == "D":
                line(x, b[1], x, b[3], INK, .3)
                s.append(f'<path d="M{n(x-1.4)} {n(y-1.2)}h2.8l-1.4 2.4z" fill="{BODY}" stroke="{INK}" stroke-width=".3"/>')
                line(x - 1.4, y + 1.2, x + 1.4, y + 1.2, INK, .4)
            elif k == "SW":
                line(x, b[1], x, y - 1.2, INK, .3); line(x, y + 1.2, x, b[3], INK, .3); line(x, y + 1.2, x - 1.5, y - 1.2, INK, .4)
            elif k == "BT":
                line(x, b[1], x, y - .5, INK, .3); line(x, y + .5, x, b[3], INK, .3)
                line(x - 1.8, y - .5, x + 1.8, y - .5, INK, .35); line(x - .9, y + .5, x + .9, y + .5, INK, .6)
            else:
                s.append(f'<rect x="{n(x-1)}" y="{n(b[1])}" width="2" height="{n(2*G)}" fill="{BODY}" stroke="{INK}" stroke-width=".3"{dash}/>')
                if k == "F": line(x, b[1], x, b[3], INK, .3)
            txt(x + 2.3, y - .3, c["ref"], 2, INK, extra='font-weight="600"')
            txt(x + 2.3, y + 2, c["value"], 1.75, MUTED)
        else:
            s.append(f'<rect x="{n(b[0])}" y="{n(b[1])}" width="{n(b[2]-b[0])}" height="{n(b[3]-b[1])}" fill="{BODY}" stroke="{INK}" stroke-width=".35"{dash}/>')
            txt(b[0], b[1] - 1, c["ref"], 2.3, INK, extra='font-weight="600"')
            txt(b[0] + 6, b[1] - 1, c["value"] + (" (optional)" if c["dnp"] else ""), 2, MUTED)
        for p in c["pins"]:
            px, py = p["xy"]
            sd = p["side"]
            net = p["net"]
            if sd in "LR":
                d = -1 if sd == "L" else 1
                edge = b[0] if sd == "L" else b[2]
                line(edge, py, px, py)
                nm = p["name"].lstrip("~")
                bar = ' text-decoration="overline"' if p["name"].startswith("~") else ""
                txt(edge - d * 1, py + .65, nm, 1.8, INK, "start" if sd == "L" else "end", bar)
                txt(edge + d * .7, py - .4, p["num"], 1.35, MUTED, "end" if sd == "L" else "start")
                if net is None:
                    line(px - .7, py - .7, px + .7, py + .7, POWER, .3); line(px - .7, py + .7, px + .7, py - .7, POWER, .3)
                else:
                    txt(px + d * .6, py + .65, net, 1.8, INK if net == "GND" else POWER if net in RAILS else WIRE,
                        "end" if sd == "L" else "start", f'font-weight="600" data-net="{net}"')
            else:
                up = sd == "T"
                line(x, b[1] if up else b[3], px, py)
                if net == "GND": ground(px, py)
                else: txt(px, py + (-.7 if up else 2.1), net, 1.8, POWER if net in RAILS else WIRE, "middle", f'font-weight="600" data-net="{net}"')
        s.append("</g>")
    x, y = 115 * G, 86 * G
    txt(x, y, "AGAP LoRa bridge, custom PCB", 5, INK, extra='font-weight="700"')
    for i, t in enumerate(["Revision A draft, 22 December 2026. Not built or tested.",
                           "Pins sharing a net name are connected.",
                           "Red names are power rails. Green names are signals.",
                           "A red cross marks a pin deliberately left unconnected.",
                           "Dashed outlines and U6, BT1, C11, J3 and J4 are optional parts.",
                           "Generated from src/design.py. Change that file, not this drawing."]):
        txt(x, y + 7 + i * 4.2, t, 2.5, MUTED)
    W, H = SHEET[0], (BLOCKS[3][2] + BLOCKS[3][4] + 4) * G  # crop the empty bottom of the sheet
    (OUT / f"{NAME}.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W*4}" height="{H*4}" font-family="Segoe UI, Helvetica, Arial, sans-serif">'
        f'<title>AGAP LoRa bridge rev A schematic</title><rect width="{W}" height="{H}" fill="#fff"/>' + "\n".join(s) + "</svg>\n",
        encoding="utf-8", newline="\n")


def tables():
    groups = {}
    for c in COMPONENTS:
        groups.setdefault((c["value"], c["mpn"], c["dnp"]), []).append(c)
    with open(OUT / "bom.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["References", "Qty", "Value", "Part or package", "Fitted", "Purpose"])
        for (v, m, d), cs in groups.items():
            w.writerow([" ".join(c["ref"] for c in cs), len(cs), v, m, "optional" if d else "yes", "; ".join(dict.fromkeys(c["desc"] for c in cs))])
    nets = {}
    for c in COMPONENTS:
        for p in c["pins"]:
            if p["net"]: nets.setdefault(p["net"], []).append([c["ref"], p["num"], p["name"]])
    with open(OUT / "netlist.csv", "w", newline="", encoding="utf-8") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["Net", "Component", "Pin", "Pin name"])
        for net in sorted(nets):
            for r in nets[net]: w.writerow([net] + r)
    parts = [dict(ref=c["ref"], value=c["value"], mpn=c["mpn"], desc=c["desc"], note=c["note"], kind=c["kind"], dnp=c["dnp"],
                  pos=c["pcb"], pads=pads(c), local=pads(c, True), pins={p["num"]: [p["name"], p["net"]] for p in c["pins"]}) for c in COMPONENTS]
    (HERE / "design-data.json").write_text(json.dumps(dict(board=BOARD, parts=parts, nets=nets, groups=NET_GROUPS), separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
    print(f"{len(COMPONENTS)} parts, {len(nets)} nets")


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    kicad(); svg(); tables()
