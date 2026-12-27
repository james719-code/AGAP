import * as THREE from 'three';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';
import { RoomEnvironment } from 'three/examples/jsm/environments/RoomEnvironment.js';
import data from './design-data.json';
import { COL, HEIGHT, add, black, box, buildBoard, buildPart, cyl, decal, gold, ipex, mat, merge, plug, round, sma, steel, text, tin, tube, whip } from './models.js';

const $ = (id) => document.getElementById(id);
const stage = $('stage');
const renderer = new THREE.WebGLRenderer({ antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 0.88;
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFShadowMap;
renderer.shadowMap.autoUpdate = false; // redrawn only when something moves
stage.prepend(renderer.domElement);
const scene = new THREE.Scene();
scene.background = new THREE.Color('#dfe6e8');
scene.environment = new THREE.PMREMGenerator(renderer).fromScene(new RoomEnvironment(), 0.04).texture;
scene.environmentIntensity = 0.55;
const camera = new THREE.PerspectiveCamera(34, 1, 1, 3000);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.minDistance = 12;
controls.maxDistance = 900;
const sun = new THREE.DirectionalLight('#fff6e8', 2.6);
sun.castShadow = true; sun.shadow.mapSize.set(4096, 4096); sun.shadow.bias = -0.0004; sun.shadow.normalBias = 0.05;
scene.add(sun, sun.target);
const floor = new THREE.Mesh(new THREE.PlaneGeometry(1200, 1200), new THREE.ShadowMaterial({ opacity: 0.2 }));
floor.rotation.x = -Math.PI / 2; floor.receiveShadow = true; scene.add(floor);
const hot = new THREE.MeshBasicMaterial({ color: COL.wire, toneMapped: false });
const hotLine = new THREE.MeshBasicMaterial({ color: COL.wire, toneMapped: false });

// ---------------------------------------------------------------- state
const views = {};
let current;
let labels = [];
const pickables = () => views[current].parts.filter((p) => p.visible);

function makeView(name, reach, ground) {
  const group = new THREE.Group();
  group.visible = false;
  scene.add(group);
  return (views[name] = { group, labels: [], parts: [], nets: {}, pulses: [], reach, ground });
}
/** A label moves and hides with its part. Use `rides` for a plain label that sits on a part without selecting it. */
const label = (v, words, x, y, z, ref, rides) => v.labels.push({ text: words, at: new THREE.Vector3(x, y, z), ref, rides: ref ?? rides });
function part(v, ref, title, body, nets, make, parent = v.group) {
  const g = new THREE.Group(); g.userData = { ref, title, body, nets }; make(g); merge(g); parent.add(g); v.parts.push(g); return g;
}

// ---------------------------------------------------------------- custom PCB
const NAMES = { U1: 'ESP32-S3 (Bluetooth)', U2: 'SX1262 LoRa radio', U3: 'USB protection', U4: 'Charger', U5: '3.3 V regulator', J1: 'USB-C', J2: 'Battery plug', U6: 'Clock (optional)', BT1: 'Clock cell (optional)', J3: 'UART (optional)', J4: 'Display (optional)', SW1: 'Reset', SW2: 'Boot', SW3: 'User', D1: 'Status LED' };

function buildPcb() {
  const v = makeView('pcb', 75, -32);
  const { w, h, t, holes } = data.board;
  buildBoard(v.group, data);
  const world = ([x, y]) => new THREE.Vector3(x - w / 2, 0.06, y - h / 2);
  for (const p of data.parts) {
    const [x, y, r] = p.pos;
    const g = part(v, p.ref, `${p.ref}: ${p.value}`, [p.desc + '.', p.dnp ? 'Optional part.' : '', p.note].filter(Boolean).join(' '), [...new Set(Object.values(p.pins).map((q) => q[1]).filter(Boolean))], (o) => buildPart(o, p));
    g.position.set(x - w / 2, 0.05, y - h / 2); g.rotation.y = (r * Math.PI) / 180;
    if (NAMES[p.ref]) label(v, NAMES[p.ref], x - w / 2, HEIGHT[p.kind] + 1, y - h / 2, p.ref);
  }
  // LoRa pigtail to a case-mounted SMA antenna
  const u2 = data.parts.find((p) => p.ref === 'U2').pos;
  const ux = u2[0] - w / 2 + 3.9; const uz = u2[1] - h / 2 - 3.2; const wall = 46; const sz = -14;
  part(v, 'ANT', 'LoRa antenna, 915 MHz band', 'Mounted on the case and joined to the radio module by an IPEX-to-SMA pigtail. Fit it before the radio ever transmits.', [], (g) => {
    plug(g, ux, 0.95, uz);
    tube(g, [[ux + 0.8, 2.3, uz], [ux + 4, 3, uz - 0.6], [ux + 9, 4.6, uz - 1.6], [wall - 8, 4.4, sz + 0.2], [wall - 4, 4, sz]], 0.57, black);
    sma(g, wall, 4, sz); whip(g, wall + 5, 4, sz);
  });
  label(v, 'LoRa antenna', wall + 16, 60, sz, 'ANT');
  label(v, 'Bluetooth antenna, keep clear', -w / 2 - 3.5, 1.5, 18 - h / 2, undefined, 'U1');

  // Battery and case, shown on request
  const lower = new THREE.Group(); lower.visible = false; v.group.add(lower);
  const floorY = -15; const x0 = -45; const z0 = -26; const z1 = 25; const top = 11;
  const caseMat = new THREE.MeshPhysicalMaterial({ color: '#e8ecee', roughness: 0.35, transparent: true, opacity: 0.38, depthWrite: false, side: THREE.DoubleSide });
  part(v, 'CASE', 'Case (illustration)', 'Shows how the parts could stack: battery below, board on standoffs, antenna through the side wall. Lid not shown. It needs about 91 × 51 × 26 mm inside, so choose a real box and check the fit.', [], (g) => {
    const wallOf = (len, holesIn) => { const s = new THREE.Shape(); s.moveTo(0, 0); s.lineTo(len, 0); s.lineTo(len, top - floorY + 2); s.lineTo(0, top - floorY + 2); s.closePath(); for (const q of holesIn) s.holes.push(q); return new THREE.ExtrudeGeometry(s, { depth: 2, bevelEnabled: false }); };
    const usb = new THREE.Path(); const ux0 = 30 - w / 2 - x0 + 2; const uy = 1.7 - floorY + 2; usb.moveTo(ux0 - 5.5, uy - 2.4); usb.lineTo(ux0 + 5.5, uy - 2.4); usb.lineTo(ux0 + 5.5, uy + 2.4); usb.lineTo(ux0 - 5.5, uy + 2.4); usb.closePath();
    const port = new THREE.Path(); port.absarc(-sz + z1 + 2, 4 - floorY + 2, 3.4, 0, Math.PI * 2);
    const put = (geometry, x, z, turn) => { const o = add(g, geometry, caseMat, x, floorY - 2, z); o.rotation.y = turn; o.castShadow = false; };
    put(wallOf(wall - x0 + 4, [usb]), x0 - 2, z1, 0); put(wallOf(wall - x0 + 4, []), x0 - 2, z0 - 2, 0);
    put(wallOf(z1 - z0 + 4, [port]), wall, z1 + 2, Math.PI / 2); put(wallOf(z1 - z0 + 4, []), x0 - 2, z1 + 2, Math.PI / 2);
    const base = box(g, wall - x0, 2, z1 - z0, (wall + x0) / 2, floorY - 1, (z0 + z1) / 2, caseMat); base.castShadow = false;
    for (const [x, y] of holes) { cyl(g, 2.6, -t - floorY, x - w / 2, (floorY - t) / 2, y - h / 2, '#f4f4f0', 2.6, 6); }
  }, lower).userData.solid = false;
  part(v, 'CELL', 'Li-ion battery, 1 cell', 'About 2,000 mAh with built-in protection. Kept away from the Bluetooth antenna end. Check the plug polarity with a meter before connecting. Size shown is typical, not a chosen part.', ['VBAT', 'GND'], (g) => {
    round(g, 54, 6.4, 34, 1.6, 5, floorY + 3.4, 0, mat('#c4ccd3', { metalness: 0.55, roughness: 0.42 }));
    box(g, 2.6, 3, 34, 32.4, floorY + 3.2, 0, '#d8a531');
    decal(g, 40, 20, 3, floorY + 6.66, 0, (c) => { text(c, 'Li-ion 3.7 V 2000 mAh', 0, -3, 2.8, '#2b3036'); text(c, 'Check polarity before connecting', 0, 3, 1.9, '#a03018'); }, 24);
  }, lower);
  const leads = new THREE.Group(); lower.add(leads);
  const jx = 56 - w / 2; const jz = 40.5 - h / 2;
  [['#c62f22', -1], ['#1d1f23', 1]].forEach(([c, k]) => tube(leads, [[33, floorY + 3.5, 12 + k], [38.5, floorY + 6, 14 + k], [39.5, -2, 17 + k], [36, 10, 18 + k], [jx + k * 1.2 + 2, 11, jz + k * 0.3], [jx + k, 5, jz]], 0.6, c));

  // Build order: small parts first, tall parts last. Offsets are where each part waits when separated.
  const stages = [['Resistors, capacitors and LED', /^(R|C|D|F)\d/, 11], ['Chips', /^U[3-6]$/, 19], ['Radio modules', /^U[12]$/, 27], ['Connectors, buttons and clock cell', /^(J|SW|BT)\d/, 35]];
  const spread = (ref, y) => { const p = data.parts.find((q) => q.ref === ref).pos; return [(p[0] - w / 2) * 0.35, y, (p[1] - h / 2) * 0.35]; };
  const byRef = (a, b) => a.ref.localeCompare(b.ref, 'en', { numeric: true });
  const boardSteps = [{ ref: 'BOARD', name: 'Bare circuit board', stage: 'Start with' }];
  for (const [stage, match, y] of stages) for (const p of data.parts.filter((q) => match.test(q.ref)).sort(byRef)) boardSteps.push({ ref: p.ref, name: `${p.ref}  ${NAMES[p.ref] ?? p.desc}`, stage, from: spread(p.ref, y) });
  boardSteps.push({ ref: 'ANT', name: 'LoRa antenna and cable', stage: 'Finish with', from: [22, 12, 0] });
  const caseSteps = [{ ref: 'CELL', name: 'Battery', stage: 'Finish with', from: [0, -14, 0] }, { ref: 'CASE', name: 'Case', stage: 'Finish with', from: [0, -45, 0] }];
  v.steps = () => (lower.visible ? [...boardSteps, ...caseSteps] : boardSteps);
  v.moved = (done) => { leads.visible = done('CELL') === 1; };
  v.pace = 0.3; v.rest = Infinity; v.netStep = Infinity;
  v.caseToggle = lower;
  label(v, 'Battery', 5, floorY + 7, 14, 'CELL'); label(v, 'Case', x0 + 8, floorY + 4, z1, 'CASE');

  // connections
  for (const [net, pins] of Object.entries(data.nets)) {
    const g = new THREE.Group(); g.visible = false; v.group.add(g); v.nets[net] = g;
    const pts = pins.flatMap(([ref, num]) => { const p = data.parts.find((q) => q.ref === ref); return p.pads[num] ? [{ at: world(p.pads[num]) }] : []; });
    for (const p of pts) add(g, new THREE.SphereGeometry(0.42, 16, 12), hot, p.at.x, 0.35, p.at.z).castShadow = false;
    if (net === 'GND') continue;
    // Shortest tree joining the pads: shows what connects, not how copper will be routed.
    const inside = [pts[0]]; const rest = pts.slice(1);
    while (rest.length) {
      let best;
      for (const a of inside) rest.forEach((b, i) => { const d = a.at.distanceTo(b.at); if (!best || d < best.d) best = { a, i, d }; });
      const [b] = rest.splice(best.i, 1); inside.push(b);
      if (best.d < 0.01) continue;
      const mid = best.a.at.clone().add(b.at).multiplyScalar(0.5); mid.y = 2 + best.d * 0.32;
      const curve = new THREE.QuadraticBezierCurve3(best.a.at, mid, b.at);
      g.add(new THREE.Mesh(new THREE.TubeGeometry(curve, 32, 0.2, 8), hotLine));
    }
  }
  v.wide = 1.75;
  v.cam = v.board = [[6, 70, 78], [5, 3, 0]];
  v.open = [[-34, 58, 112], [5, -14, 0]];
  v.away = [[6, 88, 122], [6, 15, -2]]; v.awayOpen = [[-34, 72, 160], [6, 0, 0]];
  v.intro = ['Custom PCB, revision A draft', 'One 70 × 45 mm board replacing the kit, with battery charging and an optional clock. Drag the slider to take it apart and build it again, or pick a part or connection. Lines show which pads must be joined, not the final copper routing. Markings and part shapes are illustrative.'];
  v.groups = data.groups;
}

// ---------------------------------------------------------------- dev kit
const KIT = [['LORA_SCK', 'GPIO7', 'SPI clock'], ['LORA_MISO', 'GPIO8', 'SPI data from the radio'], ['LORA_MOSI', 'GPIO9', 'SPI data to the radio'], ['LORA_NSS', 'GPIO41', 'Radio chip select'], ['LORA_NRST', 'GPIO42', 'Radio reset'], ['LORA_BUSY', 'GPIO40', 'Radio busy flag'], ['LORA_DIO1', 'GPIO39', 'Radio interrupt'], ['LORA_RF_SW', 'GPIO38', 'Antenna switch control'], ['3V3', '3V3', 'Radio supply from the XIAO regulator'], ['GND', 'GND', 'Common ground']];
function buildKit() {
  const v = makeView('kit', 75, -12);
  const sig = KIT.map((k) => k[0]);
  const upper = new THREE.Group(); v.group.add(upper); // everything attached to the XIAO
  const pcb = (g, colour) => { round(g, 21, 1.2, 17.8, 0.5, 0, 0, 0, colour); };
  part(v, 'xiao', 'Seeed XIAO ESP32S3', 'Runs the AGAP bridge firmware and talks to phones over Bluetooth LE. Powered and flashed through USB-C.', sig, (g) => {
    pcb(g, black);
    round(g, 11.6, 1.7, 10.4, 0.3, 2.6, 1.45, 0, steel); box(g, 11.9, 0.3, 10.7, 2.6, 0.75, 0, steel);
    decal(g, 11, 9.6, 2.6, 2.32, 0, (c) => { text(c, 'seeed studio', 0, -2, 1.25, '#4b5157'); text(c, 'XIAO ESP32S3', 0, 0.2, 1.4, '#4b5157'); text(c, 'BLE 5, Wi-Fi', 0, 2.3, 1, '#4b5157'); });
    const usb = new THREE.Group(); usb.position.set(-7.2, 0.6, 0); usb.rotation.y = -Math.PI / 2; buildPart(usb, { kind: 'usbc' }); g.add(usb);
    const names = [['D0', 'D1', 'D2', 'D3', 'D4', 'D5', 'D6'], ['5V', 'GND', '3V3', 'D10', 'D9', 'D8', 'D7']];
    names.forEach((row, j) => row.forEach((n, i) => { const x = -7.62 + i * 2.54; const s = j ? -1 : 1; box(g, 1.5, 1.24, 1.7, x, 0, s * 8.1, gold); cyl(g, 0.45, 1.3, x, 0, s * 7.6, black); }));
    decal(g, 20.5, 17.4, 0, 0.62, 0, (c) => names.forEach((row, j) => row.forEach((n, i) => text(c, n, -7.62 + i * 2.54, (j ? -1 : 1) * 6.55, 0.85, '#e9ecec'))));
    for (const z of [-4.6, 4.6]) { round(g, 1.6, 0.8, 2.4, 0.15, -2.7 - 1.9, 1, z * 1.02, steel); cyl(g, 0.45, 0.4, -4.6, 1.5, z * 1.02, black); }
    ipex(g, 9.1, 0.6, 5.6);
    for (let i = 0; i < 4; i++) box(g, 0.6, 0.5, 1, 9.4, 0.85, -5 + i * 1.6, i % 2 ? COL.tan : black);
    round(g, 15, 1.5, 3, 0.2, 0, -1.3, 0, black); for (let i = 0; i < 15; i++) for (const s of [-1, 1]) box(g, 0.3, 0.15, 0.5, (i - 7) * 0.95, -0.7, s * 1.65, gold);
  }, upper);
  part(v, 'wio', 'Wio-SX1262 radio board', 'Carries the SX1262 LoRa radio. Plugs under the XIAO through a board-to-board connector, so no soldering or loose wires are needed.', sig, (g) => {
    pcb(g, COL.mask);
    round(g, 15, 1.5, 3, 0.2, 0, 1.3, 0, black); for (let i = 0; i < 15; i++) for (const s of [-1, 1]) box(g, 0.3, 0.15, 0.5, (i - 7) * 0.95, 0.68, s * 1.65, gold);
    round(g, 10, 1.5, 4.8, 0.25, -3.4, 1.35, 5.2, steel); decal(g, 9.6, 4.4, -3.4, 2.12, 5.2, (c) => { text(c, 'SX1262', 0, -0.8, 1.4, '#4b5157'); text(c, '862-930 MHz', 0, 1, 0.9, '#4b5157'); });
    decal(g, 20, 5, 0, 0.62, -5.6, (c) => { text(c, 'Wio-SX1262', -3, 0, 1.7, '#f2f5f0'); });
    ipex(g, 8.4, 0.6, -5.8);
    for (let i = 0; i < 5; i++) { box(g, 1, 0.5, 0.6, 5 + (i % 3) * 1.8, 0.85, 4 + Math.floor(i / 3) * 1.8, i % 2 ? COL.tan : black); }
    for (let i = 0; i < 7; i++) for (const s of [-1, 1]) cyl(g, 0.5, 1.24, -7.62 + i * 2.54, 0, s * 8, gold);
  });
  const flex = (g, len, wide, x, y, z, colour, words) => { // printed film antenna
    round(g, len, 0.25, wide, 0.1, x, y, z, colour);
    decal(g, len - 0.6, wide - 0.6, x, y + 0.14, z, (c) => { c.strokeStyle = '#e3b765'; c.lineWidth = 0.7; c.strokeRect(-len / 2 + 1.4, -wide / 2 + 1.2, len - 2.8, wide - 2.4); c.beginPath(); c.moveTo(-len / 2 + 1.4, 0); c.lineTo(-len / 2 + 5, 0); c.stroke(); text(c, words, 2, 0, 1.7, '#ffffff'); }, 30);
    round(g, 3, 0.8, 2.4, 0.2, x - len / 2 + 1.6, y + 0.3, z, black);
  };
  part(v, 'ant-ble', 'Bluetooth antenna', 'The kit’s 2.4 GHz antenna. It connects to the XIAO. Do not swap it with the LoRa antenna.', [], (g) => {
    plug(g, 9.1, 0.65, 5.6); tube(g, [[9.9, 2.1, 5.6], [14, 4, 7.5], [20, 2.5, 13], [26, 0.6, 14]], 0.57, black); flex(g, 26, 7, 38, 0, 14, COL.ble, '2.4 GHz Bluetooth');
  }, upper);
  part(v, 'ant-lora', 'LoRa antenna', 'Must be connected before the radio ever transmits, or the radio can be damaged. The supplied one is for bench testing.', [], (g) => {
    plug(g, 8.4, 0.65, -5.8); tube(g, [[9.2, 2.1, -5.8], [14, 4, -11], [20, 2.5, -19], [25, 0.6, -21]], 0.57, black); flex(g, 36, 10, 42, 0, -21, COL.lora, 'LoRa 862-930 MHz');
  });
  part(v, 'usb', 'USB-C data cable', '5 V power and firmware flashing. Use a data cable, not a charge-only one.', [], (g) => {
    const s = 2.25; round(g, 5, 2.4, 8.2, 1.1, -13.4, s, 0, steel); round(g, 17, 6, 11, 2, -24, s, 0, '#2a2e34');
    for (let i = 0; i < 4; i++) { const r = cyl(g, 2.5 - i * 0.25, 1, -33.2 - i * 1.4, s, 0, '#2a2e34'); r.rotation.z = Math.PI / 2; }
    tube(g, [[-32, s, 0], [-42, s, 0], [-52, s - 6, 3], [-66, s - 8, 8], [-84, s - 8, 6]], 1.7, '#2a2e34');
    decal(g, 10, 4, -24, s + 3.02, 0, (c) => text(c, 'USB', 0, 0, 2.2, '#c9ced3'), 30);
  }, upper);
  const posts = new THREE.Group(); v.group.add(posts);
  KIT.forEach(([net], i) => {
    const x = -5.85 + i * 1.3;
    cyl(posts, 0.17, 1, x, 0, 0, net === 'GND' ? mat('#4b5563') : net === '3V3' ? mat('#c63d25') : gold, 0.17, 12);
    const g = new THREE.Group(); g.visible = false; cyl(g, 0.42, 1, x, 0, 0, hot, 0.42, 16); posts.add(g); v.nets[net] = g;
  });
  v.steps = () => [
    { ref: 'wio', name: 'Wio-SX1262 radio board', stage: 'Build order' },
    { ref: 'ant-lora', name: 'LoRa antenna onto the radio board', stage: 'Build order', from: [9, 9, -9] },
    { ref: 'ant-ble', name: 'Bluetooth antenna onto the XIAO', stage: 'Build order', from: [9, 9, 7] },
    { ref: 'xiao', name: 'Plug the XIAO onto the radio board', stage: 'Build order', from: [0, 0, 0] },
    { ref: 'usb', name: 'USB-C cable', stage: 'Build order', from: [-20, 0, 0] },
  ];
  v.moved = (done) => { // the XIAO carries its antenna and cable, so the whole upper group moves
    const gap = (1 - ease(done('xiao'))) * 13; upper.position.y = 4.1 + gap;
    posts.visible = gap > 0.2; posts.scale.y = Math.max(gap, 0.01); posts.position.y = 2.05 + gap / 2;
  };
  v.pace = 1.1; v.rest = 2; v.netStep = 2;
  label(v, 'XIAO ESP32S3 (Bluetooth)', 2, 3.2, 0, 'xiao'); label(v, 'Wio-SX1262 (LoRa)', 0, -2, 9, 'wio');
  label(v, 'Bluetooth antenna', 38, 1, 14, 'ant-ble'); label(v, 'LoRa antenna', 42, 1, -21, 'ant-lora'); label(v, 'USB-C power', -24, 6, 0, 'usb');
  v.wide = 1.6;
  v.cam = [[4, 66, 74], [12, 5, -3]];
  v.intro = ['Development kit, build this first', 'Two small boards that plug together. Drag the slider to build or separate them. The posts between the boards are the 10 connections the firmware uses. Board markings and post positions are simplified.'];
  v.groups = [['Between the two boards', sig]];
}

// ---------------------------------------------------------------- whole link
function buildLink() {
  const v = makeView('link', 150, 0);
  v.group.add(Object.assign(new THREE.Mesh(new THREE.CircleGeometry(170, 96), mat('#c9d6cb', { roughness: 1 })), { receiveShadow: true }));
  v.group.children[0].rotation.x = -Math.PI / 2; v.group.children[0].position.y = -0.05;
  const phone = (tint, lines) => (g) => {
    round(g, 17, 34, 2, 0.95, 0, 19, 0, mat('#22262c', { metalness: 0.5, roughness: 0.35 })); round(g, 9, 2, 7, 0.6, 0, 1, 0, '#4a525a');
    const s = decal(g, 15.6, 32.4, 0, 19, 1.03, (c) => {
      c.fillStyle = '#f6f8f8'; c.beginPath(); c.roundRect(-7.8, -16.2, 15.6, 32.4, 1.6); c.fill(); c.fillStyle = tint; c.beginPath(); c.roundRect(-7.8, -16.2, 15.6, 5.4, [1.6, 1.6, 0, 0]); c.fill();
      text(c, 'AGAP', 0, -12.9, 2.1, '#fff', 'center', 700);
      c.beginPath(); c.arc(0, -2.5, 5.2, 0, 7); c.fill(); text(c, lines[0], 0, -2.4, 2.7, '#fff', 'center', 700); text(c, lines[1], 0, 6, 1.45, '#1d2430'); text(c, lines[2], 0, 8.3, 1.2, '#5d6878');
      c.fillStyle = '#dde4e6'; c.beginPath(); c.roundRect(-6, 11, 12, 3, 1); c.fill();
    }, 30); s.rotation.x = 0;
  };
  const bridge = (g) => { // the same board in a small open case on a pole
    cyl(g, 1.6, 30, 0, 15, 0, steel); cyl(g, 6, 1.5, 0, 0.75, 0, '#4a525a');
    const k = new THREE.Group(); k.scale.setScalar(0.3); k.position.y = 34.6; g.add(k);
    round(k, 95, 16, 56, 3, 0, -8, 0, '#e9ecea'); box(k, 88, 0.6, 50, 0, 0.1, 0, '#30363c');
    for (const o of views.pcb.group.children) if (o.visible && o !== views.pcb.caseToggle && !Object.values(views.pcb.nets).includes(o)) { const c = o.clone(); c.position.y += 2; k.add(c); }
  };
  const spots = [['pa', 'Citizen phone', 'Creates the SOS in the AGAP app and hands it to a bridge or another nearby phone over Bluetooth.', -100, phone('#d1492b', ['SOS', 'Waiting for relay', 'No internet needed'])],
    ['ba', 'Bridge A', 'Stores the SOS before confirming it, then sends it over LoRa. A sent radio message does not count as delivered.', -48, bridge],
    ['bb', 'Bridge B', 'Receives over LoRa, stores, confirms to bridge A, then passes the SOS to a responder phone.', 48, bridge],
    ['pb', 'Responder phone', 'Shows the incident. It syncs with the AGAP backend when it next has internet. Replies return along the same path.', 100, phone('#1f6b5c', ['1 SOS', 'New incident', 'Received by relay'])]];
  for (const [ref, title, body, x, make] of spots) { part(v, ref, title, body, [], make).position.x = x; label(v, title, x, ref[0] === 'p' ? 37 : 26, ref[0] === 'p' ? 0 : 9, ref); }
  const arc = (a, b, h, c) => {
    const curve = new THREE.QuadraticBezierCurve3(new THREE.Vector3(...a), new THREE.Vector3((a[0] + b[0]) / 2, h, (a[2] + b[2]) / 2), new THREE.Vector3(...b));
    const dot = new THREE.MeshBasicMaterial({ color: c, toneMapped: false });
    for (let i = 0; i <= 30; i++) { const p = curve.getPoint(i / 30); add(v.group, new THREE.SphereGeometry(0.42, 10, 8), dot, p.x, p.y, p.z).castShadow = false; }
    const pulse = add(v.group, new THREE.SphereGeometry(1.7, 20, 16), dot); pulse.castShadow = false; return { curve, pulse };
  };
  const aerial = (x) => [x + 0.3 * 62, 51, -4.2];
  v.pulses = [arc([-91, 26, 0], [-62, 35, 0], 46, COL.ble), arc(aerial(-48), aerial(48), 84, COL.lora), arc([62, 35, 0], [91, 26, 0], 46, COL.ble)];
  label(v, 'Bluetooth', -76, 41, 0); label(v, 'LoRa', 18, 70, -4); label(v, 'Bluetooth', 76, 41, 0);
  v.wide = 1.6;
  v.cam = [[0, 80, 250], [0, 32, 0]];
  v.intro = ['The full link', 'An SOS crosses from one group of phones to another without internet. Blue is Bluetooth, orange is LoRa. Sizes and distances are not to scale.'];
  v.groups = [];
}

// ---------------------------------------------------------------- schematic
const sheet = $('sheet').querySelector('svg');
const FULL = sheet.getAttribute('viewBox').split(' ').map(Number);
let area = [...FULL]; // visible part of the drawing: x, y, width, height
function setArea(x, y, w) {
  const wide = clamp(w, 40, FULL[2] * 1.3); const tall = (wide * FULL[3]) / FULL[2];
  area = [clamp(x, -wide / 2, FULL[2] - wide / 2), clamp(y, -tall / 2, FULL[3] - tall / 2), wide, tall]; sheet.setAttribute('viewBox', area.join(' '));
}
const fitSheet = () => setArea(...FULL);
function zoomSheet(factor, cx, cy) {
  const r = sheet.getBoundingClientRect();
  const p = new DOMPoint(cx ?? r.left + r.width / 2, cy ?? r.top + r.height / 2).matrixTransform(sheet.getScreenCTM().inverse());
  const k = clamp(area[2] * factor, 40, FULL[2] * 1.3) / area[2];
  setArea(p.x - (p.x - area[0]) * k, p.y - (p.y - area[1]) * k, area[2] * k);
}
function pickSymbol(ref) {
  clearNet(); clearPart(); $('sheet').querySelector(`#${ref}`).classList.add('on');
  const d = views.pcb.parts.find((p) => p.userData.ref === ref).userData;
  const row = document.createElement('li'); row.className = 'wide'; const b = document.createElement('button'); b.textContent = 'Show in 3D';
  b.onclick = () => { show('pcb'); pickPart(ref); }; row.append(b);
  info(d.title, d.body, [row, ...netLinks(d.nets)]);
}
function buildSheet() {
  const v = makeView('sch', 75, 0);
  // Same on/off switch as the 3D connections, but it marks the net's name everywhere on the drawing.
  for (const name of Object.keys(data.nets)) { const marks = sheet.querySelectorAll(`[data-net="${name}"]`); v.nets[name] = { set visible(on) { marks.forEach((m) => m.classList.toggle('on', on)); } }; }
  v.cam = [[0, 50, 50], [0, 0, 0]]; v.groups = data.groups;
  v.intro = ['Schematic, revision A draft', 'Drag to move and scroll or pinch to zoom. Select a part for its details, or a connection to mark it everywhere on the drawing. Pins with the same name are connected. Not yet checked in KiCad or built.'];
  const el = $('sheet'); const touches = new Map(); let travel = 0;
  el.addEventListener('wheel', (e) => { e.preventDefault(); zoomSheet(Math.exp(clamp(e.deltaY, -200, 200) * 0.0025), e.clientX, e.clientY); }, { passive: false });
  el.addEventListener('pointerdown', (e) => { if (!touches.size) travel = 0; touches.set(e.pointerId, [e.clientX, e.clientY]); });
  addEventListener('pointermove', (e) => {
    const was = touches.get(e.pointerId); if (!was) return;
    const other = [...touches].find(([id]) => id !== e.pointerId)?.[1]; const now = [e.clientX, e.clientY];
    const far = (a, b) => Math.max(Math.hypot(a[0] - b[0], a[1] - b[1]), 1);
    if (other) zoomSheet(far(was, other) / far(now, other), other[0], other[1]);
    else { const s = sheet.getScreenCTM().a; setArea(area[0] - (now[0] - was[0]) / s, area[1] - (now[1] - was[1]) / s, area[2]); }
    travel += Math.hypot(now[0] - was[0], now[1] - was[1]); touches.set(e.pointerId, now);
  });
  for (const type of ['pointerup', 'pointercancel']) addEventListener(type, (e) => touches.delete(e.pointerId));
  el.addEventListener('click', (e) => {
    if (travel > 5) return;
    const name = e.target.closest('[data-net]')?.dataset.net; const ref = e.target.closest('g[id]')?.id;
    if (name) pickNet(name); else if (ref) pickSymbol(ref); else overview();
  });
}

// ---------------------------------------------------------------- interface
const still = matchMedia('(prefers-reduced-motion: reduce)');
const ease = (t) => t * t * (3 - 2 * t);
const clamp = (x, a, b) => Math.min(b, Math.max(a, x));
let built = 0; // steps completed, fractional while a part is moving
let goal = null; // { to, rate } while playing
let steps = [];
const last = () => steps.length - 1;

/** Place every part for the given progress: 0 is fully separated, last() is fully built. */
function setBuilt(value) {
  const v = views[current]; if (!v.steps) return;
  built = clamp(value, 0, last());
  const done = (ref) => { const i = steps.findIndex((q) => q.ref === ref); return i < 0 ? 0 : clamp(built - i + 1, 0, 1); };
  steps.forEach((q, i) => {
    const g = v.parts.find((o) => o.userData.ref === q.ref); if (!g || !q.from) return;
    const t = done(q.ref); const h = g.userData.home; const across = 1 - ease(clamp(t / 0.6, 0, 1)); const down = 1 - ease(clamp((t - 0.25) / 0.75, 0, 1));
    g.position.set(h.x + q.from[0] * across, h.y + q.from[1] * down, h.z + q.from[2] * across);
  });
  v.moved?.(done);
  $('build').value = (built / last()) * 1000;
  const placed = Math.floor(built + 0.001); const next = steps[placed + 1];
  $('status').textContent = next ? `${placed + 1} of ${steps.length} placed. Next: ${next.name}` : `All ${steps.length} placed`;
  $('build').setAttribute('aria-valuetext', $('status').textContent);
  document.querySelectorAll('#parts button').forEach((b, i) => {
    b.classList.toggle('done', i <= placed);
    if (i === Math.min(placed + (built > placed + 0.001 ? 1 : 0), last())) {
      if (b.getAttribute('aria-current') !== 'step') { b.setAttribute('aria-current', 'step'); const box = $('side'); const r = b.getBoundingClientRect(); const o = box.getBoundingClientRect(); if (goal && (r.top < o.top || r.bottom > o.bottom)) box.scrollTop += r.top - o.top - o.height / 2; }
    } else b.removeAttribute('aria-current');
  });
  $('play').textContent = goal?.play ? 'Pause' : 'Build';
  reframe();
  if (selected) box3.setFromObject(selected);
  renderer.shadowMap.needsUpdate = true; dirty = true;
}
function go(to, seconds, play = false) {
  to = clamp(to, 0, last());
  if (still.matches || Math.abs(to - built) < 0.001) { goal = null; return setBuilt(to); }
  goal = { to, rate: (to - built) / seconds, play }; setBuilt(built);
}
function listParts() {
  const v = views[current]; steps = v.steps?.() ?? []; let stage; let ol;
  $('parts').replaceChildren(...steps.reduce((out, q, i) => {
    if (q.stage !== stage) { stage = q.stage; const h = document.createElement('h3'); h.textContent = stage; ol = document.createElement('ol'); ol.start = i + 1; out.push(h, ol); }
    const item = document.createElement('li'); const b = document.createElement('button'); b.textContent = q.name;
    b.onclick = () => { if (q.ref === 'BOARD') overview(); else pickPart(q.ref); go(i, Math.min(1.6, Math.max(0.5, Math.abs(i - built) * v.pace))); };
    item.append(b); ol.append(item); return out;
  }, []));
}
function tab(name) {
  document.querySelectorAll('[data-tab]').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.tab === name)));
  $('parts').hidden = name !== 'parts'; $('nets').hidden = name !== 'nets';
}
let net = null;
let selected = null;
const box3 = new THREE.BoxHelper(new THREE.Object3D(), COL.wire); box3.visible = false; scene.add(box3);
let dirty = true;

function info(title, body, extra) {
  $('title').textContent = title; $('body').textContent = body; $('extra').replaceChildren(...(extra ?? []));
}
const li = (t) => { const e = document.createElement('li'); e.textContent = t; return e; };
const netLinks = (nets) => nets.map((q) => { const e = document.createElement('li'); const b = document.createElement('button'); b.className = 'link'; b.textContent = q; b.onclick = () => pickNet(q); e.append(b); return e; });
function clearNet() {
  if (net) views[current].nets[net].visible = false;
  net = null; document.querySelectorAll('button[data-net]').forEach((b) => b.setAttribute('aria-pressed', 'false'));
}
function clearPart() { $('sheet').querySelector('g.on')?.classList.remove('on'); selected = null; box3.visible = false; }
function pickNet(name) {
  const same = net === name; clearNet(); clearPart();
  if (same) return overview();
  const v = views[current]; const step = Math.min(v.netStep, last()); // connections only line up at this point in the build
  if (current === 'pcb' ? built < step : built > step) { goal = null; setBuilt(step); }
  net = name; v.nets[name].visible = true;
  document.querySelector(`button[data-net="${name}"]`).setAttribute('aria-pressed', 'true');
  if (current === 'kit') { const k = KIT.find((q) => q[0] === name); info(name, `${k[2]}. On the XIAO this is ${k[1]}${k[1].startsWith('GPIO') ? ', and the custom PCB uses the same pin' : ''}.`); }
  else info(name, name === 'GND' && current === 'pcb' ? 'Joined by a ground plane across the board, so only the pads are marked.' : 'Joins these pins:', data.nets[name].slice(0, 40).map(([r, p, m]) => li(`${r} pin ${p}${m === p ? '' : ` (${m})`}`)));
  dirty = true;
}
function pickPart(ref) {
  const g = pickables().find((q) => q.userData.ref === ref); if (!g) return;
  clearNet(); selected = g; box3.setFromObject(g); box3.visible = true;
  const d = g.userData;
  const zoom = document.createElement('li'); const zb = document.createElement('button'); zb.textContent = 'Zoom to part'; zb.onclick = () => focus(g); zoom.className = 'wide'; zoom.append(zb);
  info(d.title, d.body, [zoom, ...netLinks(d.nets)]);
  dirty = true;
}
function focus(g) {
  framed = false; glide = null;
  const b = new THREE.Box3().setFromObject(g); const c = b.getCenter(new THREE.Vector3()); const r = Math.max(b.getSize(new THREE.Vector3()).length(), 5);
  const dir = camera.position.clone().sub(controls.target).normalize(); controls.target.copy(c); camera.position.copy(c).addScaledVector(dir, r * 2.4 * Math.max(1, 1 / camera.aspect)); controls.update(); dirty = true;
}
function overview() { clearNet(); clearPart(); info(...views[current].intro); dirty = true; }
/** Camera position and target for the current view, further back while parts are separated. */
function framing() {
  const v = views[current]; const apart = v.away && built < last() - 0.001;
  const [p, t] = (apart ? (v.caseToggle.visible ? v.awayOpen : v.away) : v.cam).map((a) => new THREE.Vector3(...a));
  // Step back on narrow screens so the whole subject stays in frame.
  const k = Math.max(1, (v.wide ?? 1.45) / camera.aspect);
  return [p.sub(t).multiplyScalar(k).add(t), t];
}
let framed = true; // false once someone moves the camera themselves
let glide = null;
function fit() {
  if (current === 'sch') return fitSheet();
  const [p, t] = framing();
  controls.enableDamping = false; controls.update(); controls.enableDamping = true; // use up leftover spin before moving the camera
  camera.position.copy(p); controls.target.copy(t); controls.update(); framed = true; glide = null; dirty = true;
}
function reframe() { // ease to the right distance, unless the camera has been moved by hand
  if (!framed) return;
  if (still.matches) return fit();
  const [p, t] = framing(); if (glide ? glide.p.distanceTo(p) > 0.01 : camera.position.distanceTo(p) > 0.5) glide = { p, t };
}
controls.addEventListener('start', () => { framed = false; glide = null; });
function show(name) {
  if (current) { overview(); views[current].group.visible = false; }
  current = name; const v = views[name]; v.group.visible = true;
  document.querySelectorAll('[data-view]').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.view === name)));
  $('nets').replaceChildren(...v.groups.map(([title, nets]) => {
    const f = document.createElement('section'); const h = document.createElement('h3'); h.textContent = title; f.append(h);
    for (const q of nets) { const b = document.createElement('button'); b.className = 'net'; b.dataset.net = q; b.textContent = q; b.setAttribute('aria-pressed', 'false'); b.onclick = () => pickNet(q); f.append(b); }
    return f;
  }));
  labels.forEach((l) => l.el.remove());
  labels = v.labels.map((l) => { const el = document.createElement(l.ref ? 'button' : 'span'); el.className = 'tag'; el.textContent = l.text; if (l.ref) el.onclick = () => pickPart(l.ref); $('tags').append(el); return { ...l, el }; });
  const flat = name === 'sch'; $('sheet').hidden = !flat; $('zoomin').hidden = $('zoomout').hidden = !flat; $('top').hidden = $('labelbox').hidden = flat;
  $('casebox').hidden = !v.caseToggle; $('buildbar').hidden = $('tabs').hidden = !v.steps; // the link and schematic views have nothing to build
  floor.position.y = v.ground; floor.visible = name !== 'link';
  sun.position.set(v.reach * 0.7, v.reach * 1.9, v.reach * 0.9); Object.assign(sun.shadow.camera, { left: -v.reach, right: v.reach, top: v.reach, bottom: -v.reach, near: 1, far: v.reach * 5 }); sun.shadow.camera.updateProjectionMatrix();
  camera.setViewOffset(stage.clientWidth, stage.clientHeight, 0, $('tools').offsetHeight / 2 - 8, stage.clientWidth, stage.clientHeight);
  goal = null; listParts(); renderer.shadowMap.needsUpdate = true; tab(v.steps ? 'parts' : 'nets'); setBuilt(v.rest); overview(); fit();
}
document.querySelectorAll('[data-view]').forEach((b) => (b.onclick = () => show(b.dataset.view)));
$('reset').onclick = () => { overview(); fit(); };
$('top').onclick = () => { framed = false; glide = null; const t = controls.target; const d = camera.position.distanceTo(t); camera.position.set(t.x, t.y + d, t.z + 0.01); controls.update(); dirty = true; };
$('labels').onchange = (e) => { $('tags').hidden = !e.target.checked; };
$('zoomin').onclick = () => zoomSheet(0.7);
$('zoomout').onclick = () => zoomSheet(1 / 0.7);
$('build').oninput = (e) => { goal = null; clearNet(); setBuilt((e.target.value / 1000) * last()); };
$('apart').onclick = () => { clearNet(); go(0, 1.8); };
$('play').onclick = () => { if (goal?.play) { goal = null; return setBuilt(built); } clearNet(); clearPart(); if (built >= last() - 0.001) setBuilt(0); go(last(), (last() - built) * views[current].pace, true); };
document.querySelectorAll('[data-tab]').forEach((b) => (b.onclick = () => tab(b.dataset.tab)));
$('case').onchange = (e) => { const v = views.pcb; if (selected && /^(CASE|CELL)$/.test(selected.userData.ref)) overview(); v.caseToggle.visible = e.target.checked; floor.position.y = v.ground = e.target.checked ? -64 : -32; v.cam = e.target.checked ? v.open : v.board; goal = null; listParts(); setBuilt(Infinity); fit(); };
let down;
renderer.domElement.addEventListener('pointerdown', (e) => { down = [e.clientX, e.clientY]; });
renderer.domElement.addEventListener('pointerup', (e) => {
  if (!down || Math.hypot(e.clientX - down[0], e.clientY - down[1]) > 5) return;
  const r = renderer.domElement.getBoundingClientRect();
  const ray = new THREE.Raycaster();
  ray.setFromCamera(new THREE.Vector2(((e.clientX - r.left) / r.width) * 2 - 1, 1 - ((e.clientY - r.top) / r.height) * 2), camera);
  let o = ray.intersectObjects(pickables().filter((p) => p.userData.solid !== false && (p.parent.visible)), true)[0]?.object;
  while (o && !o.userData.ref) o = o.parent;
  if (o) pickPart(o.userData.ref); else overview();
});
controls.addEventListener('change', () => { dirty = true; });
let started = false;
new ResizeObserver(() => {
  const w = stage.clientWidth; const h = stage.clientHeight; if (!w || !h) return;
  renderer.setSize(w, h); camera.aspect = w / h; camera.setViewOffset(w, h, 0, $('tools').offsetHeight / 2 - 8, w, h); dirty = true; // lift the scene clear of the build bar
  if (!started) { started = true; show(views[location.hash.slice(1)] ? location.hash.slice(1) : 'kit'); }
}).observe(stage);

buildKit(); buildPcb(); buildSheet(); buildLink(); // the link view reuses the PCB model
for (const v of Object.values(views)) for (const p of v.parts) p.userData.home = p.position.clone();
const v3 = new THREE.Vector3();
let before = 0;
renderer.setAnimationLoop((now) => {
  const dt = Math.min((now - before) / 1000, 0.5); before = now;
  if (glide) {
    const a = 1 - Math.exp(-dt * 4); camera.position.lerp(glide.p, a); controls.target.lerp(glide.t, a); dirty = true;
    if (camera.position.distanceTo(glide.p) < 0.1) glide = null;
  }
  controls.update();
  if (!current) return;
  if (goal) {
    const next = built + goal.rate * dt;
    if ((goal.to - next) * goal.rate <= 0) { const { to } = goal; goal = null; setBuilt(to); } else setBuilt(next);
  }
  const v = views[current];
  if (v.pulses.length) {
    const t = still.matches ? 1.5 : (now / 1400) % v.pulses.length;
    v.pulses.forEach((p, i) => { p.pulse.visible = Math.floor(t) === i; if (p.pulse.visible) p.pulse.position.copy(p.curve.getPoint(t - i)); });
    if (!still.matches) dirty = true;
  }
  if (!dirty) return;
  dirty = false;
  renderer.render(scene, camera);
  const w = stage.clientWidth; const h = stage.clientHeight; const taken = [];
  // Nearest labels win; ones that would overlap are hidden until you zoom in.
  labels.map((l) => ({ l, d: l.at.distanceTo(camera.position) - (l.ref && /^(U1|U2|J1|CELL|CASE)$/.test(l.ref) ? 500 : 0) })).sort((a, b) => a.d - b.d).forEach(({ l }) => {
    const ride = l.rides && views[current].parts.find((p) => p.userData.ref === l.rides); const show = !ride || ride.parent.visible;
    v3.copy(l.at); if (ride) v3.add(ride.position).sub(ride.userData.home).add(ride.parent.position);
    v3.project(camera);
    const lw = l.text.length * 6.7 + 14; const x = ((v3.x + 1) / 2) * w; const y = ((1 - v3.y) / 2) * h;
    const r = [x - lw / 2, y - 24, x + lw / 2, y];
    const ok = show && r[0] > 0 && r[2] < w && r[1] > 0 && r[3] < h && !taken.some((q) => r[0] < q[2] && q[0] < r[2] && r[1] < q[3] && q[1] < r[3]);
    l.el.style.visibility = ok ? '' : 'hidden'; l.el.style.transform = `translate(${x}px, ${y}px) translate(-50%, -100%)`;
    if (ok) taken.push(r);
  });
});
