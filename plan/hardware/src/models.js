// Detailed three.js models for the board parts. Units are mm; y is up; each part's origin is on the board surface.
import * as THREE from 'three';
import { mergeGeometries } from 'three/examples/jsm/utils/BufferGeometryUtils.js';
import { RoundedBoxGeometry } from 'three/examples/jsm/geometries/RoundedBoxGeometry.js';

export const COL = { mask: '#14594b', black: '#1c1f24', plastic: '#24282e', steel: '#c9ced3', tin: '#d7dadd', gold: '#d9a441', cream: '#efece2', tan: '#b98d5f', wire: '#ff5a2b', ble: '#2f6fe0', lora: '#e2552f' };
const mats = {};
export const mat = (color, o = {}) => (mats[color + JSON.stringify(o)] ??= new THREE.MeshStandardMaterial({ color, roughness: 0.62, metalness: 0, ...o }));
export const steel = mat(COL.steel, { metalness: 0.9, roughness: 0.32 });
export const tin = mat(COL.tin, { metalness: 0.85, roughness: 0.38 });
export const gold = mat(COL.gold, { metalness: 0.95, roughness: 0.28 });
export const black = mat(COL.black, { roughness: 0.5 });
const epoxy = mat(COL.plastic, { roughness: 0.75 });
const cream = mat(COL.cream);
const m = (x) => (typeof x === 'string' ? mat(x) : x);

const geos = {};
const geo = (key, make) => (geos[key] ??= make());
export function add(parent, geometry, material, x = 0, y = 0, z = 0) {
  const o = new THREE.Mesh(geometry, m(material));
  o.position.set(x, y, z); o.castShadow = o.receiveShadow = true; parent.add(o); return o;
}
export const box = (p, w, h, d, x, y, z, c) => add(p, geo(`b${w},${h},${d}`, () => new THREE.BoxGeometry(w, h, d)), c, x, y, z);
export const round = (p, w, h, d, r, x, y, z, c) => add(p, geo(`r${w},${h},${d},${r}`, () => new RoundedBoxGeometry(w, h, d, 3, r)), c, x, y, z);
export const cyl = (p, r, h, x, y, z, c, r2 = r, seg = 36) => add(p, geo(`c${r},${h},${r2},${seg}`, () => new THREE.CylinderGeometry(r2, r, h, seg)), c, x, y, z);
export function tube(p, pts, r, c) {
  const curve = new THREE.CatmullRomCurve3(pts.map((q) => new THREE.Vector3(...q)));
  add(p, new THREE.TubeGeometry(curve, 60, r, 12), c); return curve;
}

/** Flat drawing on a surface facing up. draw(ctx) works in mm with the origin at the centre. */
export function decal(p, w, d, x, y, z, draw, scale = 40) {
  const c = document.createElement('canvas'); c.width = Math.round(w * scale); c.height = Math.round(d * scale);
  const g = c.getContext('2d'); g.scale(scale, scale); g.translate(w / 2, d / 2); draw(g);
  const t = new THREE.CanvasTexture(c); t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = 8;
  const o = new THREE.Mesh(new THREE.PlaneGeometry(w, d), new THREE.MeshStandardMaterial({ map: t, transparent: true, roughness: 0.7, polygonOffset: true, polygonOffsetFactor: -2 }));
  o.rotation.x = -Math.PI / 2; o.position.set(x, y, z); o.receiveShadow = true; p.add(o); return o;
}
export function text(g, s, x, y, size, color = '#fff', align = 'center', weight = 600) {
  // Canvas fonts below 1 px are unreliable, so draw at 10x and scale down.
  g.save(); g.translate(x, y); g.scale(0.1, 0.1); g.font = `${weight} ${size * 10}px "Segoe UI", Arial, sans-serif`;
  g.fillStyle = color; g.textAlign = align; g.textBaseline = 'middle'; g.fillText(s, 0, 0); g.restore();
}
const mark = (p, w, d, y, lines, size, color = '#b9bec4', x = 0, z = 0) => decal(p, w, d, x, y, z, (g) => lines.forEach((l, i) => text(g, l, 0, (i - (lines.length - 1) / 2) * size * 1.35, size, color)), 60);

function gull(p, side, z, reach, bodyH, width) {
  // L-shaped lead: out of the body, down, and flat on the pad.
  const s = side;
  box(p, 0.4, 0.13, width, s * (reach - 0.65), bodyH * 0.5, z, tin);
  box(p, 0.13, bodyH * 0.5, width, s * (reach - 0.45), bodyH * 0.27, z, tin);
  box(p, 0.5, 0.13, width, s * (reach - 0.22), 0.07, z, tin);
}
function shield(p, w, h, d, x, y, z) {
  round(p, w, h, d, 0.3, x, y + h / 2, z, steel);
  box(p, w + 0.24, 0.35, d + 0.24, x, y + 0.18, z, steel);
}
export function ipex(p, x, y, z) {
  box(p, 2.6, 0.35, 2.6, x, y + 0.18, z, cream); cyl(p, 1, 0.9, x, y + 0.6, z, gold); cyl(p, 0.62, 0.92, x, y + 0.62, z, black); cyl(p, 0.18, 1, x, y + 0.62, z, gold);
}
export function plug(p, x, y, z) { cyl(p, 1.35, 0.7, x, y + 1.15, z, gold); cyl(p, 1.05, 0.25, x, y + 1.6, z, gold); }

export const HEIGHT = { wroom: 3.2, wio: 2.95, qfn16: 0.9, 'sot23-6': 1.2, 'sot23-5': 1.2, so8: 1.6, usbc: 3.3, hdr3: 8.5, hdr4: 8.5, jst2: 6, '0603': 0.5, '0805': 1, '1206': 0.7, sw: 2.2, coin: 3.2 };
/** Body outline seen from above, used for the silkscreen. */
export const SIZE = { wroom: [18, 25.5], wio: [11.6, 13.2], qfn16: [3.6, 3.6], 'sot23-6': [3.4, 3], 'sot23-5': [3.4, 3], so8: [6.2, 5], usbc: [9.2, 8.8], hdr3: [7.7, 2.6], hdr4: [10.2, 2.6], jst2: [6, 4.6], '0603': [2.5, 1.1], '0805': [2.9, 1.6], '1206': [4, 1.9], sw: [7.2, 5.2], coin: [15.8, 12.6] };

const RCODE = { '5.1k': '5101', '1.8k 1%': '1801', '3.09k 1%': '3091', '68k 1%': '6802', '10k 1%': '1002', '10k': '1002', '100k': '1003', '220k 1%': '2203', '1k': '1001', '4.7k': '4701' };

const BUILD = {
  wroom(p) {
    box(p, 18, 0.8, 25.5, 0, 0.4, 0, black);
    shield(p, 15.8, 2.3, 17.5, 0, 0.8, 2.9);
    mark(p, 14, 12, 3.13, ['ESPRESSIF', 'ESP32-S3-WROOM-1', 'N8'], 1.35, '#4b5157', 0, 2.5);
    decal(p, 17, 6, 0, 0.82, -9.6, (g) => { // meandered antenna
      g.strokeStyle = COL.gold; g.lineWidth = 0.55; g.lineJoin = 'miter'; g.beginPath(); g.moveTo(-7.4, 2.9); g.lineTo(-7.4, -2.3);
      let up = true; for (let x = -5.6; x <= 5.6; x += 1.85) { g.lineTo(x, up ? -2.3 : 1.2); g.lineTo(x, up ? 1.2 : -2.3); up = !up; }
      g.lineTo(7.2, up ? -2.3 : 1.2); g.stroke(); g.beginPath(); g.moveTo(-5.9, 2.9); g.lineTo(-5.9, -2.3); g.stroke();
    });
    const pin = (x, z, turn) => { const o = box(p, turn ? 0.9 : 0.5, 0.86, turn ? 0.5 : 0.9, x, 0.42, z, gold); o.castShadow = false; };
    for (let i = 0; i < 14; i++) for (const s of [-1, 1]) pin(s * 8.62, -5.26 + 1.27 * i, true);
    for (let i = 0; i < 12; i++) pin((i - 5.5) * 1.27, 12.37, false);
  },
  wio(p) {
    box(p, 11.6, 0.8, 11, 0, 0.5, 0, COL.mask);
    // L-shaped shield leaves the antenna socket clear at the top right.
    shield(p, 7.4, 2, 10, -1.8, 0.9, 0); shield(p, 3.3, 2, 6, 3.6, 0.9, 2);
    mark(p, 7, 6, 2.93, ['Wio-SX1262', '862-930 MHz'], 1, '#4b5157', -1.8, 0);
    ipex(p, 3.9, 0.9, -3.2);
    for (let i = 0; i < 8; i++) box(p, 0.6, 0.16, 1.5, -4.47 + 1.27 * i, 0.12, 5.7, gold);
    for (let i = 0; i < 4; i++) box(p, 0.6, 0.16, 1.5, -3.2 + 1.27 * i, 0.12, -5.7, gold);
  },
  qfn16(p, d) {
    box(p, 3, 0.85, 3, 0, 0.45, 0, epoxy); mark(p, 2.8, 2.8, 0.89, ['BQ', '24074'], 0.68);
    for (let i = 0; i < 4; i++) { const o = (i - 1.5) * 0.5; for (const s of [-1, 1]) { box(p, 0.3, 0.22, 0.25, s * 1.42, 0.12, o, tin); box(p, 0.25, 0.22, 0.3, o, 0.12, s * 1.42, tin); } }
    cyl(p, 0.16, 0.02, -1.1, 0.89, -1.1, '#8b9198');
  },
  sot(p, d) {
    round(p, 1.6, 1, 2.9, 0.1, 0, 0.68, 0, epoxy); mark(p, 2.6, 1.4, 1.19, [d.ref === 'U5' ? '75733' : 'USBLC6'], 0.55).rotation.z = Math.PI / 2;
    for (const [n, [x, y]] of Object.entries(d.local)) gull(p, Math.sign(x), y, 1.45, 1.2, 0.4);
    cyl(p, 0.13, 0.02, -0.5, 1.19, -1.15, '#8b9198');
  },
  so8(p) {
    round(p, 3.9, 1.35, 4.9, 0.12, 0, 0.88, 0, epoxy); mark(p, 3.7, 3, 1.57, ['DS3231', 'M'], 0.8);
    for (let i = 0; i < 4; i++) for (const s of [-1, 1]) gull(p, s, (i - 1.5) * 1.27, 3, 1.6, 0.42);
    cyl(p, 0.28, 0.02, -1.4, 1.565, -1.9, '#8b9198');
  },
  usbc(p) {
    // Hollow shell with a tongue and contacts inside.
    const s = new THREE.Shape(); const pill = (q, w, h) => { const r = h / 2; const a = w / 2 - r; q.moveTo(-a, -r); q.lineTo(a, -r); q.absarc(a, 0, r, -Math.PI / 2, Math.PI / 2, false); q.lineTo(-a, r); q.absarc(-a, 0, r, Math.PI / 2, Math.PI * 1.5, false); };
    pill(s, 8.94, 3.2); const hole = new THREE.Path(); pill(hole, 8.34, 2.6); s.holes.push(hole);
    add(p, new THREE.ExtrudeGeometry(s, { depth: 7.3, bevelEnabled: false, curveSegments: 16 }), steel, 0, 1.65, -3.35);
    box(p, 8, 2.4, 1.2, 0, 1.65, -2.7, black); box(p, 6.7, 0.7, 5, 0, 1.65, 0.2, black);
    for (let i = 0; i < 12; i++) for (const y of [1.28, 2.02]) box(p, 0.26, 0.04, 3.4, (i - 5.5) * 0.5, y, 0.8, gold);
    for (const x of [-4.32, 4.32]) for (const z of [-2.5, 1.7]) box(p, 0.35, 1.5, 1.4, x, 0.5, z, steel);
    for (const x of [-3.2, -2.4, -1.75, -1.25, -0.75, -0.25, 0.25, 0.75, 1.25, 1.75, 2.4, 3.2]) box(p, 0.28, 0.14, 1, x, 0.08, -3.8, tin);
  },
  hdr(p, d) {
    const n = +d.kind[3];
    for (let i = 0; i < n; i++) { const x = (i - (n - 1) / 2) * 2.54; round(p, 2.5, 2.5, 2.5, 0.3, x, 1.25, 0, black); box(p, 0.64, 11.2, 0.64, x, 2.9, 0, gold); }
  },
  jst2(p) {
    box(p, 5.9, 0.8, 4.5, 0, 0.4, 0, cream); box(p, 5.9, 6, 0.6, 0, 3, -1.95, cream);
    for (const s of [-1, 1]) { box(p, 0.6, 6, 4.5, s * 2.65, 3, 0, cream); box(p, 1.4, 6, 0.6, s * 2.25, 3, 1.95, cream); box(p, 0.5, 8, 0.5, s, 1.4, 0, tin); }
  },
  sw(p) {
    round(p, 5.1, 1.2, 5.1, 0.15, 0, 0.65, 0, epoxy); box(p, 4.7, 0.2, 4.7, 0, 1.32, 0, steel); cyl(p, 1.6, 0.9, 0, 1.75, 0, black);
    for (const x of [-1, 1]) { for (const z of [-1, 1]) cyl(p, 0.3, 0.06, x * 1.9, 1.44, z * 1.9, tin); for (const z of [-1.85, 1.85]) box(p, 1.1, 0.16, 0.7, x * 3, 0.1, z, tin); }
  },
  coin(p) {
    round(p, 13.4, 0.6, 12.6, 0.2, 0, 0.35, 0, black);
    cyl(p, 6.25, 1.5, 0, 1.4, 0, steel); cyl(p, 5.6, 0.5, 0, 2.3, 0, steel); mark(p, 9, 6, 2.57, ['+', 'CR1220', '3 V'], 1.25, '#5a6066');
    for (const s of [-1, 1]) { box(p, 1, 2.7, 4, s * 6.8, 1.35, 0, steel); box(p, 2.2, 0.25, 4, s * 6, 2.72, 0, steel); box(p, 1.4, 0.2, 3, s * 7.3, 0.1, 0, tin); }
  },
  chip(p, d) {
    const [w, z] = { '0603': [1.6, 0.8], '0805': [2, 1.25], 1206: [3.2, 1.6] }[d.kind]; const h = HEIGHT[d.kind]; const k = d.ref[0];
    const body = k === 'C' ? COL.tan : k === 'D' ? '#f3f1e6' : k === 'F' ? '#2d6a45' : '#17191c';
    box(p, w * 0.62, k === 'C' ? h * 0.96 : h * 0.9, z * 0.97, 0, h / 2, 0, body);
    for (const s of [-1, 1]) { round(p, w * 0.2, h, z, 0.05, s * w * 0.4, h / 2, 0, tin); box(p, 0.35, h * 0.35, z * 0.9, s * (w / 2 + 0.14), h * 0.18, 0, tin); }
    if (k === 'R') mark(p, 1, 0.7, h * 0.95 + 0.01, [RCODE[d.value] ?? ''], 0.36, '#e8e8e8');
    if (k === 'D') round(p, 0.9, 0.35, 0.7, 0.12, 0, h + 0.05, 0, mat('#6fe07e', { emissive: '#2fae44', emissiveIntensity: 0.7, roughness: 0.25 }));
    if (k === 'F') mark(p, 1.8, 1.2, h * 0.95 + 0.01, ['1A'], 0.75, '#f0f0f0');
  },
};
export function buildPart(p, d) {
  const k = d.kind;
  (BUILD[k] ?? (k.startsWith('sot') ? BUILD.sot : k.startsWith('hdr') ? BUILD.hdr : BUILD.chip))(p, d);
}

/** Join a finished part's meshes by material, so it draws in a few calls instead of dozens. */
export function merge(group) {
  group.updateMatrixWorld(true);
  const inverse = group.matrixWorld.clone().invert(); const sets = new Map();
  group.traverse((o) => { if (o.isMesh) { const k = `${o.material.uuid}${o.castShadow}`; sets.set(k, [...(sets.get(k) ?? []), o]); } });
  const out = [...sets.values()].map((list) => {
    const joined = mergeGeometries(list.map((o) => { const g = (o.geometry.index ? o.geometry.toNonIndexed() : o.geometry.clone()); g.clearGroups(); return g.applyMatrix4(new THREE.Matrix4().multiplyMatrices(inverse, o.matrixWorld)); }));
    const mesh = new THREE.Mesh(joined, list[0].material); mesh.castShadow = list[0].castShadow; mesh.receiveShadow = list[0].receiveShadow; return mesh;
  });
  group.clear(); group.add(...out);
}

export function sma(p, x, y, z) { // bulkhead connector pointing along +x
  const g = new THREE.Group(); g.position.set(x, y, z); g.rotation.z = -Math.PI / 2; p.add(g);
  cyl(g, 2.1, 4, 0, -3, 0, gold); cyl(g, 4.4, 1.6, 0, -0.6, 0, gold, 4.4, 6); cyl(g, 4.6, 0.5, 0, 0.45, 0, steel); cyl(g, 4.4, 1.8, 0, 3.9, 0, gold, 4.4, 6);
  cyl(g, 2.75, 10, 0, 3, 0, gold); for (let i = 0; i < 9; i++) cyl(g, 3.15, 0.35, 0, 1.6 + i * 0.7, 0, gold);
}
export function whip(p, x, y, z, len = 48) { // hinged rod antenna standing up from an SMA socket
  const a = cyl(p, 4.1, 9, x + 4, y, z, black); a.rotation.z = Math.PI / 2;
  for (let i = 0; i < 12; i++) { const t = (i / 12) * Math.PI * 2; box(p, 7, 0.5, 0.5, x + 3.6, y + Math.cos(t) * 4.1, z + Math.sin(t) * 4.1, black); }
  const k = cyl(p, 4.2, 7, x + 11, y, z, black); k.rotation.x = Math.PI / 2;
  cyl(p, 4.1, len, x + 11, y + 2 + len / 2, z, black, 3.3); add(p, new THREE.SphereGeometry(3.3, 24, 12), black, x + 11, y + 2 + len, z);
  cyl(p, 4.3, 1.2, x + 11, y + 7, z, COL.lora);
}

/** Printed circuit board with solder mask, pads, silkscreen, plated holes and a visible glass-fibre edge. */
export function buildBoard(group, data) {
  const { w, h, t, holes } = data.board;
  const outline = () => {
    const s = new THREE.Shape(); const a = w / 2; const b = h / 2; const r = 2.5;
    s.moveTo(-a + r, -b); s.lineTo(a - r, -b); s.absarc(a - r, -b + r, r, -Math.PI / 2, 0); s.lineTo(a, b - r); s.absarc(a - r, b - r, r, 0, Math.PI / 2);
    s.lineTo(-a + r, b); s.absarc(-a + r, b - r, r, Math.PI / 2, Math.PI); s.lineTo(-a, -b + r); s.absarc(-a + r, -b + r, r, Math.PI, Math.PI * 1.5);
    for (const [x, y] of holes) { const o = new THREE.Path(); o.absarc(x - a, b - y, 1.6, 0, Math.PI * 2, true); s.holes.push(o); }
    return s;
  };
  const core = add(group, new THREE.ExtrudeGeometry(outline(), { depth: t - 0.08, bevelEnabled: false, curveSegments: 24 }), '#b9a463', 0, -t + 0.04, 0); core.rotation.x = -Math.PI / 2;
  const S = 40;
  const face = (draw, y, flip) => {
    const c = document.createElement('canvas'); c.width = w * S; c.height = h * S; const g = c.getContext('2d'); g.scale(S, S); draw(g);
    const tx = new THREE.CanvasTexture(c); tx.colorSpace = THREE.SRGBColorSpace; tx.anisotropy = 16; tx.repeat.set(1 / w, 1 / h); tx.offset.set(0.5, 0.5);
    const o = add(group, new THREE.ShapeGeometry(outline(), 24), new THREE.MeshPhysicalMaterial({ map: tx, roughness: 0.7, envMapIntensity: 0.6, clearcoat: 0.12, clearcoatRoughness: 0.35, side: flip ? THREE.BackSide : THREE.FrontSide }), 0, y, 0);
    o.rotation.x = -Math.PI / 2; o.castShadow = false;
  };
  const base = (g) => {
    g.fillStyle = '#0f4a3e'; g.fillRect(0, 0, w, h); // bare edge
    g.fillStyle = COL.mask; g.beginPath(); g.roundRect(0.5, 0.5, w - 1, h - 1, 2); g.fill(); // ground plane under the mask
    g.fillStyle = '#0f4a3e'; g.fillRect(0, 8, 0.9, 20);
    for (const [x, y] of holes) { g.fillStyle = COL.gold; g.beginPath(); g.arc(x, y, 2.8, 0, 7); g.fill(); }
  };
  const PAD = { wroom: [0.9, 1.5], wio: [0.6, 2.2], qfn16: [0.28, 0.6], so8: [0.6, 1.5], usbc: [0.3, 1.1], jst2: [1.4, 1.4], hdr3: [1.7, 1.7], hdr4: [1.7, 1.7], '0603': [0.95, 0.8], '0805': [1.4, 1], '1206': [1.8, 1.1], sw: [4.4, 1.2], coin: [3.4, 2] };
  face((g) => {
    base(g);
    const rects = data.parts.map((p) => { let [a, b] = SIZE[p.kind]; if (p.pos[2] % 180) [a, b] = [b, a]; return [p.pos[0] - a / 2, p.pos[1] - b / 2, p.pos[0] + a / 2, p.pos[1] + b / 2]; });
    const taken = [...rects, ...holes.map(([x, y]) => [x - 3, y - 3, x + 3, y + 3])];
    data.parts.forEach((p, i) => {
      g.save(); g.translate(p.pos[0], p.pos[1]); g.rotate((-p.pos[2] * Math.PI) / 180);
      const [a, b] = SIZE[p.kind]; const k = p.kind; g.strokeStyle = '#eef3ee'; g.lineWidth = 0.15;
      if (!['wroom', 'usbc'].includes(k)) {
        if (/^(0603|0805|1206)$/.test(k)) { for (const s of [-1, 1]) { g.beginPath(); g.moveTo(-0.45, (s * b) / 2 + s * 0.12); g.lineTo(0.45, (s * b) / 2 + s * 0.12); g.stroke(); } } else g.strokeRect(-a / 2 - 0.25, -b / 2 - 0.25, a + 0.5, b + 0.5);
      }
      for (const [num, q] of Object.entries(p.local)) {
        let [pw, pl] = PAD[k] ?? [0.6, 1.1]; // width along the edge, length away from the body
        const sideways = ['0603', '0805', '1206', 'sw', 'coin', 'so8'].includes(k) || k.startsWith('sot') || (k === 'wroom' && Math.abs(q[0]) > 8) || (k === 'qfn16' && Math.abs(q[0]) > 1.4);
        if (sideways) [pw, pl] = [pl, pw];
        if (k === 'wroom' && num === '41') { pw = pl = 3.9; } if (k === 'qfn16' && num === '17') pw = pl = 1.7;
        if (k === 'usbc' && num === 'SH') pw = 1;
        g.fillStyle = COL.gold; g.beginPath();
        if (k.startsWith('hdr') || k === 'jst2') { if (num === '1') g.rect(q[0] - 0.85, q[1] - 0.85, 1.7, 1.7); else g.arc(q[0], q[1], 0.85, 0, 7); } else g.rect(q[0] - pw / 2, q[1] - pl / 2, pw, pl);
        g.fill();
      }
      if (p.local['1'] && !/^(0603|0805|1206|sw|coin)$/.test(k)) { const q = p.local['1']; g.fillStyle = '#eef3ee'; g.beginPath(); const [dx, dy] = k === 'wio' ? [-1.4, 1.2] : k.startsWith('hdr') || k === 'jst2' ? [-2.6, 0] : [-0.9, -1]; g.arc(q[0] + dx, q[1] + dy, 0.25, 0, 7); g.fill(); }
      g.restore();
    });
    // Reference designators go in the first free spot around each part.
    data.parts.forEach((p, i) => {
      const [x0, y0, x1, y1] = rects[i]; const small = /^(0603|0805|1206)$/.test(p.kind); const s = small ? 0.95 : 1.25; const tw = p.ref.length * s * 0.62; const cx = (x0 + x1) / 2; const cy = (y0 + y1) / 2;
      for (const [x, y] of [[cx, y0 - s * 0.75], [cx, y1 + s * 0.75], [x1 + tw / 2 + 0.4, cy], [x0 - tw / 2 - 0.4, cy], [x0 + tw / 2, y0 - s * 0.95]]) {
        const r = [x - tw / 2, y - s / 2, x + tw / 2, y + s / 2];
        if (r[0] < 0.6 || r[1] < 0.5 || r[2] > w - 0.6 || r[3] > h - 0.5 || taken.some((q) => r[0] < q[2] && q[0] < r[2] && r[1] < q[3] && q[1] < r[3])) continue;
        taken.push(r); text(g, p.ref, x, y, s, '#f4f7f2'); break;
      }
    });
    text(g, 'AGAP LoRa bridge', 42.5, 22.9, 1.3, '#f4f7f2', 'center', 700); text(g, 'rev A draft', 42.5, 24.4, 0.95, '#f4f7f2');
  }, 0.045, false);
  face((g) => { base(g); g.save(); g.translate(w / 2, h / 2); g.scale(-1, 1); text(g, 'AGAP', 0, -3, 7, '#f4f7f2', 'center', 700); text(g, 'LoRa bridge, custom PCB rev A draft', 0, 3.5, 2, '#f4f7f2'); text(g, 'Fit the LoRa antenna before transmitting', 0, 7.5, 1.6, '#f4f7f2'); g.restore(); }, -t - 0.005, true);
  // Plated mounting holes
  for (const [x, y] of holes) { const r = add(group, new THREE.CylinderGeometry(1.6, 1.6, t + 0.06, 32, 1, true), mat(COL.gold, { metalness: 0.95, roughness: 0.3, side: THREE.DoubleSide }), x - w / 2, -t / 2 + 0.02, y - h / 2); r.castShadow = false; }
}
