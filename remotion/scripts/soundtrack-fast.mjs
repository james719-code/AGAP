import { createHash } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

/**
 * Pure Node.js DSP Soundtrack & SFX Generator for AGAP FastPromo
 *
 * Architecture:
 * - 44100 Hz, Stereo (2 channels), PCM16 (.wav)
 * - 150 BPM (12 frames/beat, 48 frames/bar at 30 fps)
 * - 864 frames total = 28.80s = 1,270,080 samples/channel
 * - Dual-bus mix: dryL/dryR (drums, bass, sub-impacts, air transitions) +
 *   sendL/sendR (melodic motifs, chimes, mesh pings) through a tempo-locked
 *   150 BPM stereo ping-pong delay (200ms 8th-note L->R, 400ms quarter R->L).
 * - Smooth 2-pole SVF low-pass filtering + crossfaded chord voices (zero clicks).
 * - Dynamic 3-act arrangement with breakdown contrast & restrained, varied SFX.
 */

const SAMPLE_RATE = 44100;
const CHANNELS = 2;
const FPS = 30;
const BPM = 150;
const TOTAL_FRAMES = 864;
const DURATION_SEC = TOTAL_FRAMES / FPS; // 28.80s exact
const TOTAL_SAMPLES = Math.round(SAMPLE_RATE * DURATION_SEC); // 1,270,080
const TAU = Math.PI * 2;

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const REMOTION_ROOT = join(SCRIPT_DIR, '..');
const REPO_ROOT = join(REMOTION_ROOT, '..');
const OUT_REMOTION = join(REMOTION_ROOT, 'public', 'soundtrack-fast.wav');
const OUT_BRANDING = join(REPO_ROOT, 'branding', 'audio', 'soundtrack-fast.wav');

const f2t = (frame) => frame / FPS;
const midiToHz = (m) => 440 * 2 ** ((m - 69) / 12);
const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);
const smoothstep = (x, a, b) => {
  const t = clamp((x - a) / (b - a), 0, 1);
  return t * t * (3 - 2 * t);
};

// Deterministic PRNG for repeatable air, percussion & texture
let rngState = 0x73c4a91d;
function randBipolar() {
  rngState = (Math.imul(rngState, 1664525) + 1013904223) >>> 0;
  return rngState / 2147483648 - 1;
}

// Dual-bus mix buffers
const dryL = new Float64Array(TOTAL_SAMPLES);
const dryR = new Float64Array(TOTAL_SAMPLES);
const sendL = new Float64Array(TOTAL_SAMPLES);
const sendR = new Float64Array(TOTAL_SAMPLES);

function addToBus(busL, busR, idx, l, r) {
  if (idx >= 0 && idx < TOTAL_SAMPLES) {
    busL[idx] += l;
    busR[idx] += r;
  }
}

function addDry(idx, l, r) {
  addToBus(dryL, dryR, idx, l, r);
}

function addDryPanned(idx, val, pan = 0) {
  const angle = (clamp(pan, -1, 1) + 1) * 0.25 * Math.PI;
  addDry(idx, val * Math.cos(angle), val * Math.sin(angle));
}

function addWet(idx, l, r, sendRatio = 0.55) {
  addDry(idx, l, r);
  addToBus(sendL, sendR, idx, l * sendRatio, r * sendRatio);
}

function addWetPanned(idx, val, pan = 0, sendRatio = 0.55) {
  const angle = (clamp(pan, -1, 1) + 1) * 0.25 * Math.PI;
  addWet(idx, val * Math.cos(angle), val * Math.sin(angle), sendRatio);
}

// Warm band-limited sawtooth (first 6 harmonics) for smooth filtered synths
function warmSaw(phase, harmonics = 6) {
  let s = 0;
  for (let h = 1; h <= harmonics; h++) {
    s += Math.sin(phase * h) / (h * (1 + 0.08 * h));
  }
  return s * 0.56;
}

// ---------------------------------------------------------------------------
// 1. 3-Act Harmonic & Arrangement Sections (aligned to FastPromo.tsx scenes)
// ---------------------------------------------------------------------------
// Note reference: D2=38, F2=41, G2=43, A2=45, Bb2=46, C3=48, D3=50, E3=52,
// F3=53, G3=55, A3=57, Bb3=58, C4=60, D4=62, E4=64, F4=65, G4=67, A4=69, Bb4=70, C5=72, D5=74, E5=76, F5=77
const HARMONY = [
  // Act I: Scene 1 Cold Open (0..95) — dark atmospheric Dm9 drone
  { start: 0, end: 96, bass: 38, chord: [50, 57, 60, 64], cutoff: 580, energy: 0.42, mode: 'intro' },

  // Act II-A: Scene 2 Brand Drop (96..191) — Fmaj7 -> Cadd9
  { start: 96, end: 144, bass: 41, chord: [53, 57, 60, 64], cutoff: 1450, energy: 0.80, mode: 'groove' },
  { start: 144, end: 192, bass: 48, chord: [55, 60, 62, 67], cutoff: 1650, energy: 0.84, mode: 'groove' },

  // Act II-B: Scene 3 Drag SOS (192..311) — Dm9 -> Bbmaj7 -> C
  { start: 192, end: 240, bass: 38, chord: [50, 57, 60, 64], cutoff: 1550, energy: 0.86, mode: 'groove' },
  { start: 240, end: 288, bass: 46, chord: [53, 58, 62, 65], cutoff: 1700, energy: 0.90, mode: 'groove' },
  { start: 288, end: 312, bass: 48, chord: [55, 60, 64, 67], cutoff: 1800, energy: 0.90, mode: 'groove' },

  // Act II-C: Scene 4 BLE Mesh Breakdown (312..431) — airy minimal precision
  { start: 312, end: 360, bass: 38, chord: [50, 57, 60, 64], cutoff: 980, energy: 0.62, mode: 'breakdown' },
  { start: 360, end: 408, bass: 43, chord: [55, 58, 62, 65], cutoff: 1120, energy: 0.68, mode: 'breakdown' },
  { start: 408, end: 432, bass: 45, chord: [57, 60, 64, 69], cutoff: 1950, energy: 0.78, mode: 'swell' },

  // Act III-A: Scene 5 Command GIS Peak (432..551) — Fmaj7 -> C -> Dm7
  { start: 432, end: 480, bass: 41, chord: [53, 57, 60, 64], cutoff: 2350, energy: 1.00, mode: 'peak' },
  { start: 480, end: 528, bass: 48, chord: [55, 60, 64, 67], cutoff: 2500, energy: 1.00, mode: 'peak' },
  { start: 528, end: 552, bass: 38, chord: [50, 57, 60, 65], cutoff: 2200, energy: 0.95, mode: 'peak' },

  // Act III-B: Scene 6 Two-Way Replies (552..671) — bright hopeful lift
  { start: 552, end: 600, bass: 46, chord: [53, 58, 62, 65], cutoff: 1850, energy: 0.80, mode: 'lift' },
  { start: 600, end: 648, bass: 45, chord: [52, 57, 60, 67], cutoff: 1950, energy: 0.82, mode: 'lift' },
  { start: 648, end: 672, bass: 48, chord: [55, 60, 65, 67], cutoff: 2100, energy: 0.86, mode: 'lift' },

  // Act III-C: Scene 7 Readiness Drive (672..767) — Dm9 -> Bbmaj7 -> Csus4 -> C
  { start: 672, end: 720, bass: 38, chord: [50, 57, 60, 64], cutoff: 2250, energy: 0.94, mode: 'drive' },
  { start: 720, end: 744, bass: 46, chord: [53, 58, 62, 65], cutoff: 2400, energy: 0.96, mode: 'drive' },
  { start: 744, end: 768, bass: 48, chord: [55, 60, 65, 67], cutoff: 2550, energy: 0.98, mode: 'drive' },

  // Outro: Scene 8 CTA Closer (768..863) — warm resolving Fmaj7 (with major 3rd A3)
  { start: 768, end: 864, bass: 41, chord: [53, 57, 60, 64], cutoff: 1900, energy: 0.64, mode: 'outro' },
];

function getHarmonyIndexAtFrame(f) {
  for (let i = 0; i < HARMONY.length; i++) {
    if (f >= HARMONY[i].start && f < HARMONY[i].end) return i;
  }
  return HARMONY.length - 1;
}

// ---------------------------------------------------------------------------
// 2. Dry Precision Percussion (NO delay sent on drums!)
// ---------------------------------------------------------------------------
const kickFrames = [];
function triggerKick(frame, gain = 1.0, subDepth = 1.0) {
  kickFrames.push(frame);
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.26 * SAMPLE_RATE);
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = 42 + 104 * Math.exp(-t * 38);
    phase += (TAU * freq) / SAMPLE_RATE;
    const body = Math.sin(phase) * Math.exp(-t * (12.5 - subDepth * 1.5));
    const click = Math.sin(TAU * 1650 * t) * Math.exp(-t * 480) * 0.22;
    const sat = Math.tanh((body * 1.35 + click) * 1.15) * 0.84;
    const env = Math.min(1, t / 0.0014);
    addDry(startIdx + i, sat * env * gain, sat * env * gain);
  }
}

function triggerSnare(frame, gain = 1.0, tight = false) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const dur = tight ? 0.13 : 0.22;
  const len = Math.round(dur * SAMPLE_RATE);
  let hp = 0;
  let prev = 0;
  let lp = 0;
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = 178 + 115 * Math.exp(-t * 58);
    phase += (TAU * freq) / SAMPLE_RATE;
    const tone = Math.sin(phase) * Math.exp(-t * (tight ? 32 : 20)) * 0.48;
    const n = randBipolar();
    hp = 0.88 * (hp + n - prev);
    prev = n;
    lp += 0.36 * (hp - lp);
    const snap = lp * Math.exp(-t * (tight ? 28 : 15)) * 0.80;
    const env = Math.min(1, t / 0.001);
    const s = (tone + snap) * env * gain;
    addDry(startIdx + i, s, s * 0.98);
  }
}

function triggerSnapClap(frame, gain = 0.42, pan = 0.05) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.14 * SAMPLE_RATE);
  let hp = 0;
  let prev = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const burst =
      Math.exp(-t * 46) +
      0.55 * Math.exp(-Math.max(0, t - 0.011) * 38) * (t > 0.011 ? 1 : 0);
    const n = randBipolar();
    hp = 0.84 * (hp + n - prev);
    prev = n;
    lp += 0.34 * (hp - lp);
    const wood = Math.sin(TAU * 940 * t) * Math.exp(-t * 68) * 0.28;
    const s = (lp * burst * 0.82 + wood) * gain;
    addDryPanned(startIdx + i, s, pan);
  }
}

function triggerRimTick(frame, gain = 0.24, pan = 0, pitchHz = 1180) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.05 * SAMPLE_RATE);
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const s =
      (Math.sin(TAU * pitchHz * t) * 0.7 + Math.sin(TAU * pitchHz * 2.4 * t) * 0.3) *
      Math.exp(-t * 95) *
      Math.min(1, t / 0.0008) *
      gain;
    addDryPanned(startIdx + i, s, pan);
  }
}

function triggerHat(frame, gain = 0.16, open = false, pan = 0) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const dur = open ? 0.17 : 0.048;
  const len = Math.round(dur * SAMPLE_RATE);
  let hp1 = 0;
  let hp2 = 0;
  let prev1 = 0;
  let prev2 = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const n = randBipolar();
    hp1 = 0.74 * (hp1 + n - prev1);
    prev1 = n;
    hp2 = 0.76 * (hp2 + hp1 - prev2);
    prev2 = hp1;
    const decay = Math.exp(-t * (open ? 17 : 72));
    const env = Math.min(1, t / 0.0008);
    addDryPanned(startIdx + i, hp2 * decay * env * gain, pan);
  }
}

function triggerTom(frame, startHz = 155, endHz = 72, gain = 0.42, pan = 0) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.16 * SAMPLE_RATE);
  let phase = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = endHz + (startHz - endHz) * Math.exp(-t * 36);
    phase += (TAU * freq) / SAMPLE_RATE;
    const body = Math.sin(phase) * 0.72 + Math.sin(phase * 2) * 0.18;
    const n = randBipolar();
    lp += 0.18 * (n - lp);
    const stick = lp * Math.exp(-t * 48) * 0.32;
    const s = (body * Math.exp(-t * 19) + stick) * Math.min(1, t / 0.0015) * gain;
    addDryPanned(startIdx + i, s, pan);
  }
}

function triggerCymbalShimmer(frame, gain = 0.08) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.65 * SAMPLE_RATE);
  const safeGain = Math.min(0.08, gain);
  const freqs = [1840, 2490, 3120, 3980, 4860];
  let lp = 0;
  let hp = 0;
  let prev = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    let metal = 0;
    for (let j = 0; j < freqs.length; j++) {
      metal += Math.sin(TAU * freqs[j] * t) * (1 / (1 + j * 0.45));
    }
    metal *= 0.18;
    const n = randBipolar();
    hp = 0.78 * (hp + n - prev);
    prev = n;
    lp += 0.24 * (hp - lp);
    const env = Math.min(1, t / 0.012) * Math.exp(-t * 4.8);
    const s = (metal * 0.6 + lp * 0.35) * env * safeGain;
    addDry(startIdx + i, s * 0.94, s * 1.06);
  }
}

// Schedule evolving 3-act percussion
// Act I (0..95): Sparse heartbeat pulse + rimshot, zero busy drum loop
triggerKick(0, 0.56, 1.0);
triggerRimTick(24, 0.22, -0.15, 1120);
triggerKick(48, 0.58, 1.0);
triggerKick(66, 0.44, 0.8);
triggerRimTick(72, 0.18, 0.15, 1260);
triggerRimTick(84, 0.22, -0.15, 1340);

// Act II-A: Brand Drop (96..191) — Syncopated 2-step modern groove
for (let barStart = 96; barStart < 192; barStart += 48) {
  triggerKick(barStart + 0, 0.64);
  triggerKick(barStart + 18, 0.46);
  triggerKick(barStart + 24, 0.60);
  triggerKick(barStart + 42, 0.42);
  triggerSnare(barStart + 12, 0.40, false);
  triggerSnare(barStart + 36, 0.42, false);
  for (let s = 0; s < 48; s += 6) {
    triggerHat(barStart + s, s % 12 === 6 ? 0.15 : 0.07, s === 42, s % 12 === 6 ? 0.22 : -0.18);
  }
}

// Act II-B: Drag SOS (192..311) — Tighter driving percussion
for (let f = 192; f < 312; f += 24) {
  triggerKick(f, 0.66);
  if (f + 18 < 312 && f % 48 === 0) triggerKick(f + 18, 0.44);
  if (f + 12 < 312) triggerSnare(f + 12, 0.44, true);
  for (let sub = 0; sub < 24 && f + sub < 312; sub += 3) {
    const accent = sub % 12 === 6 ? 0.16 : sub % 6 === 3 ? 0.075 : 0.06;
    triggerHat(f + sub, accent, sub === 18, sub % 2 === 0 ? -0.2 : 0.24);
  }
}

// Act II-C: BLE Mesh Breakdown (312..431) — Minimal precision rim & sub pulse
for (let f = 312; f < 408; f += 24) {
  triggerKick(f, 0.54, 1.1);
  if (f + 12 < 408) triggerRimTick(f + 12, 0.26, 0.18, 1280);
  if (f + 18 < 408) triggerRimTick(f + 18, 0.14, -0.22, 1680);
  if (f + 6 < 408) triggerHat(f + 6, 0.09, false, 0.25);
}
// Gentle percussive turnaround into 432 drop (NO machine-gun snare roll)
triggerKick(408, 0.56);
triggerTom(420, 145, 78, 0.34, -0.25);
triggerTom(426, 120, 66, 0.38, 0.25);

// Act III-A: Command GIS Peak (432..551) — Full energy syncopated drums + shimmer
triggerCymbalShimmer(432, 0.08);
for (let f = 432; f < 552; f += 24) {
  triggerKick(f, 0.72);
  if (f + 18 < 552 && f % 48 === 24) triggerKick(f + 18, 0.48);
  if (f + 12 < 552) {
    triggerSnare(f + 12, 0.48, false);
    triggerSnapClap(f + 12, 0.22, 0.18);
  }
  for (let sub = 0; sub < 24 && f + sub < 552; sub += 3) {
    const accent = sub % 12 === 6 ? 0.19 : 0.085;
    triggerHat(f + sub, accent, sub === 18, sub % 2 === 0 ? -0.24 : 0.24);
  }
}

// Act III-B: Two-Way Replies Lift (552..671) — Lighter hopeful snap groove
for (let f = 552; f < 672; f += 24) {
  triggerKick(f, 0.60);
  if (f + 12 < 672) triggerSnapClap(f + 12, 0.42, 0.12);
  if (f + 6 < 672) triggerHat(f + 6, 0.13, false, -0.22);
  if (f + 18 < 672) triggerHat(f + 18, 0.15, true, 0.22);
}

// Act III-C: Readiness Drive (672..767) — Forward drive + clean tom/snare turnaround
for (let f = 672; f < 744; f += 24) {
  triggerKick(f, 0.68);
  if (f + 12 < 744) triggerSnare(f + 12, 0.45, true);
  for (let sub = 0; sub < 24 && f + sub < 744; sub += 3) {
    triggerHat(f + sub, sub % 12 === 6 ? 0.17 : 0.08, sub === 18, 0.2);
  }
}
// Crisp on-grid turnaround fill (744..767)
triggerKick(744, 0.62);
triggerSnare(750, 0.30, true);
triggerKick(756, 0.54);
triggerSnare(762, 0.36, true);
triggerSnapClap(762, 0.24, 0);

// Outro: CTA Closer (768..863) — One clean resolving hit + silky air shimmer
triggerKick(768, 0.54, 1.0);
triggerCymbalShimmer(768, 0.075);

// ---------------------------------------------------------------------------
// 3. Precompute Sample-Level Sidechain Ducking from Kick Events
// ---------------------------------------------------------------------------
const sidechainEnv = new Float64Array(TOTAL_SAMPLES);
sidechainEnv.fill(1.0);
for (const kf of kickFrames) {
  const kStart = Math.round(f2t(kf) * SAMPLE_RATE);
  const duckLen = Math.round(0.22 * SAMPLE_RATE);
  for (let i = 0; i < duckLen; i++) {
    const idx = kStart + i;
    if (idx >= TOTAL_SAMPLES) break;
    const t = i / SAMPLE_RATE;
    const env = 0.28 + 0.72 * (1 - Math.exp(-t / 0.062));
    if (env < sidechainEnv[idx]) sidechainEnv[idx] = env;
  }
}

// ---------------------------------------------------------------------------
// 4. Warm Filtered Pad & Smooth Bass (Zero-Click Crossfaded Harmony)
// ---------------------------------------------------------------------------
const chordPhaseCurrL = [0, 0, 0, 0];
const chordPhaseCurrR = [0, 0, 0, 0];
const chordPhasePrevL = [0, 0, 0, 0];
const chordPhasePrevR = [0, 0, 0, 0];
let prevHarmonyIdx = 0;
let currHarmonyIdx = 0;
let chordFadeT = 1.0;

// 2-pole LPF state for stereo pad & mono bass
let padLpL1 = 0;
let padLpL2 = 0;
let padLpR1 = 0;
let padLpR2 = 0;
let bassPhase = 0;
let bassSubPhase = 0;
let bassLp = 0;
let smoothedBassHz = midiToHz(HARMONY[0].bass);

for (let k = 0; k < TOTAL_SAMPLES; k++) {
  const t = k / SAMPLE_RATE;
  const frameFloat = t * FPS;
  const frame = Math.min(TOTAL_FRAMES - 1, Math.floor(frameFloat));
  const hIdx = getHarmonyIndexAtFrame(frame);

  if (hIdx !== currHarmonyIdx) {
    prevHarmonyIdx = currHarmonyIdx;
    currHarmonyIdx = hIdx;
    chordFadeT = 0.0;
    for (let i = 0; i < 4; i++) {
      chordPhasePrevL[i] = chordPhaseCurrL[i];
      chordPhasePrevR[i] = chordPhaseCurrR[i];
    }
  }
  chordFadeT = Math.min(1.0, chordFadeT + 1 / (0.22 * SAMPLE_RATE)); // 220ms smooth crossfade
  const xf = chordFadeT * chordFadeT * (3 - 2 * chordFadeT);

  const curr = HARMONY[currHarmonyIdx];
  const prev = HARMONY[prevHarmonyIdx];
  const duck = sidechainEnv[k];
  const introFade = smoothstep(frameFloat, 0, 6);
  const outroFade = 1 - smoothstep(frameFloat, 822, 860);
  const masterEnv = introFade * outroFade;

  // --- A. Warm Filtered Bass ---
  const targetBassHz = midiToHz(curr.bass);
  smoothedBassHz += (targetBassHz - smoothedBassHz) * 0.008; // silky portamento
  bassPhase += (TAU * smoothedBassHz) / SAMPLE_RATE;
  bassSubPhase += (TAU * smoothedBassHz) / SAMPLE_RATE;

  let bassGain = 0;
  if (curr.mode === 'intro') {
    const tBeat = (frameFloat % 24) / FPS;
    bassGain = 0.19 * (0.55 + 0.45 * Math.exp(-tBeat * 3.5));
  } else if (curr.mode === 'outro') {
    const tCta = Math.max(0, (frameFloat - 768) / FPS);
    bassGain = 0.15 * Math.min(1, tCta / 0.02) * Math.exp(-tCta * 1.65);
  } else {
    // Syncopated 8th-note pocket (muted slightly in breakdown)
    const eighthT = (frameFloat % 6) / FPS;
    const eighthIdx = Math.floor(frameFloat / 6);
    const patternVel = curr.mode === 'breakdown'
      ? (eighthIdx % 4 === 0 ? 0.75 : 0.28)
      : (eighthIdx % 2 === 0 ? 0.95 : 0.72);
    const localEnv = Math.min(1, eighthT / 0.006) * Math.exp(-eighthT * (curr.mode === 'breakdown' ? 8.5 : 6.2));
    bassGain = 0.26 * curr.energy * patternVel * localEnv * duck;
  }

  const rawBass = Math.sin(bassSubPhase) * 0.76 + warmSaw(bassPhase, 4) * 0.44;
  const bassAlpha = clamp((TAU * (curr.mode === 'intro' ? 240 : 420)) / SAMPLE_RATE, 0.01, 0.4);
  bassLp += bassAlpha * (rawBass - bassLp);
  const bassOut = bassLp * bassGain * masterEnv;

  // --- B. Crossfaded Warm Stereo Chord Pad ---
  let sumL = 0;
  let sumR = 0;
  for (let i = 0; i < 4; i++) {
    const hzC = midiToHz(curr.chord[i]);
    const hzP = midiToHz(prev.chord[i]);
    const det = 0.48 + i * 0.14;

    chordPhaseCurrL[i] += (TAU * (hzC - det)) / SAMPLE_RATE;
    chordPhaseCurrR[i] += (TAU * (hzC + det)) / SAMPLE_RATE;
    chordPhasePrevL[i] += (TAU * (hzP - det)) / SAMPLE_RATE;
    chordPhasePrevR[i] += (TAU * (hzP + det)) / SAMPLE_RATE;

    const wCL = warmSaw(chordPhaseCurrL[i], 5);
    const wCR = warmSaw(chordPhaseCurrR[i], 5);
    const wPL = warmSaw(chordPhasePrevL[i], 5);
    const wPR = warmSaw(chordPhasePrevR[i], 5);

    sumL += wPL * (1 - xf) + wCL * xf;
    sumR += wPR * (1 - xf) + wCR * xf;
  }

  // Filter swell in Act I (72..95) & Act II-C (408..431); smooth warm close in Outro (768..855)
  let extraCutoff = 0;
  if (frame >= 72 && frame < 96) {
    extraCutoff = 1100 * smoothstep(frameFloat, 72, 95);
  } else if (frame >= 408 && frame < 432) {
    extraCutoff = 1400 * smoothstep(frameFloat, 408, 431);
  }

  const cutoffHz =
    curr.mode === 'outro'
      ? 1900 - 1420 * smoothstep(frameFloat, 768, 855)
      : curr.cutoff + extraCutoff;
  const padAlpha = clamp((TAU * cutoffHz) / SAMPLE_RATE, 0.02, 0.48);
  padLpL1 += padAlpha * (sumL * 0.25 - padLpL1);
  padLpL2 += padAlpha * (padLpL1 - padLpL2);
  padLpR1 += padAlpha * (sumR * 0.25 - padLpR1);
  padLpR2 += padAlpha * (padLpR1 - padLpR2);

  const tBeat = (frameFloat % 12) / FPS;
  const padPump =
    curr.mode === 'intro' || curr.mode === 'outro'
      ? curr.mode === 'outro'
        ? Math.exp(-Math.max(0, (frameFloat - 768) / FPS) * 0.65)
        : 0.52 + 0.48 * smoothstep(frameFloat, 48, 95)
      : 0.46 + 0.54 * Math.exp(-tBeat * 4.2);

  const padVol =
    (curr.mode === 'outro' ? 0.28 : curr.mode === 'intro' ? 0.095 : 0.115 * curr.energy) *
    padPump *
    (curr.mode === 'intro' || curr.mode === 'outro' ? 1 : 0.42 + 0.58 * duck) *
    masterEnv;

  addDry(k, bassOut + padLpL2 * padVol, bassOut + padLpR2 * padVol);
}

// ---------------------------------------------------------------------------
// 5. Expressive Melodic Motifs & Plucks (Sent through Tempo-Synced Delay Bus)
// ---------------------------------------------------------------------------
function addPluckNote(startFrame, midi, durSec = 0.28, gain = 0.14, pan = 0, bright = 1.0) {
  const startIdx = Math.round(f2t(startFrame) * SAMPLE_RATE);
  const len = Math.round(durSec * SAMPLE_RATE);
  const hz = midiToHz(midi);
  let p1 = 0;
  let p2 = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    p1 += (TAU * hz) / SAMPLE_RATE;
    p2 += (TAU * hz * 1.0025) / SAMPLE_RATE;
    const raw = (warmSaw(p1, 5) + warmSaw(p2, 5)) * 0.5;
    const cutoff = 550 + 2600 * bright * Math.exp(-t * 11);
    const alpha = clamp((TAU * cutoff) / SAMPLE_RATE, 0.02, 0.5);
    lp += alpha * (raw - lp);
    const env = Math.min(1, t / 0.004) * Math.exp(-t * (4.5 / durSec));
    addWetPanned(startIdx + i, lp * env * gain, pan, 0.58);
  }
}

// Act I (f=48..84): Sparse tense melodic call
addPluckNote(48, 69, 0.45, 0.11, -0.2, 0.55); // A4
addPluckNote(60, 72, 0.42, 0.12, 0.2, 0.65);  // C5
addPluckNote(72, 74, 0.48, 0.13, 0.0, 0.80);  // D5

// Act II-A: Brand Drop — Melodic Motif A (96..191)
const motifA = [
  [96, 69, 0.34], [105, 72, 0.26], [114, 74, 0.40], [126, 76, 0.30], [135, 72, 0.34],
  [144, 67, 0.34], [153, 72, 0.26], [162, 74, 0.36], [174, 76, 0.34], [183, 79, 0.30],
];
for (const [f, m, dur] of motifA) {
  addPluckNote(f, m, dur, 0.13, (m % 2 === 0 ? -0.18 : 0.18), 0.95);
}

// Act II-B: Drag SOS — Rhythmic harmonic motif (192..306)
const motifSOS = [
  [192, 74, 0.28], [204, 72, 0.24], [216, 69, 0.32], [228, 72, 0.24],
  [240, 77, 0.38], [258, 74, 0.28], [270, 72, 0.26], [288, 76, 0.36], [300, 79, 0.28],
];
for (const [f, m, dur] of motifSOS) {
  addPluckNote(f, m, dur, 0.12, 0.14, 0.90);
}

// Act II-C: BLE Mesh Breakdown — Sparse crystalline notes leaving room for mesh pings
const motifMesh = [
  [312, 74, 0.32], [324, 69, 0.30], [348, 72, 0.36],
  [372, 74, 0.34], [396, 76, 0.38], [414, 79, 0.42],
];
for (const [f, m, dur] of motifMesh) {
  addPluckNote(f, m, dur, 0.11, -0.22, 0.72);
}

// Act III-A: Command GIS Peak — Soaring Melodic Motif B (432..546)
const motifB = [
  [432, 72, 0.36], [441, 77, 0.32], [450, 76, 0.34], [462, 72, 0.30], [471, 74, 0.36],
  [480, 79, 0.40], [492, 76, 0.32], [504, 74, 0.34], [516, 72, 0.32],
  [528, 77, 0.38], [540, 76, 0.32],
];
for (const [f, m, dur] of motifB) {
  addPluckNote(f, m, dur, 0.145, 0.12, 1.15);
}

// Act III-B: Two-Way Replies — Uplifting airy phrase (552..666)
const motifReplies = [
  [552, 74, 0.34], [564, 77, 0.32], [588, 76, 0.34],
  [600, 72, 0.36], [624, 77, 0.34], [648, 79, 0.42],
];
for (const [f, m, dur] of motifReplies) {
  addPluckNote(f, m, dur, 0.125, -0.15, 0.92);
}

// Act III-C: Readiness Drive (672..762)
const motifDrive = [
  [672, 74, 0.30], [684, 77, 0.28], [696, 76, 0.28], [708, 74, 0.30],
  [720, 77, 0.32], [732, 79, 0.32], [744, 81, 0.40],
];
for (const [f, m, dur] of motifDrive) {
  addPluckNote(f, m, dur, 0.14, 0.16, 1.05);
}

// Warm Rhodes-style electric piano chord bloom with gentle rolled onset
function addWarmElectricChord(frame, midis, durSec = 2.1, gain = 0.14) {
  const baseIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const rollSamples = Math.round(0.015 * SAMPLE_RATE);
  const len = Math.round(durSec * SAMPLE_RATE);
  const voiceGain = gain / Math.max(1, midis.length);

  for (let v = 0; v < midis.length; v++) {
    const hz = midiToHz(midis[v]);
    const startIdx = baseIdx + v * rollSamples;
    const pan = -0.24 + (v / Math.max(1, midis.length - 1)) * 0.48;
    for (let i = 0; i < len; i++) {
      const t = i / SAMPLE_RATE;
      const fund = Math.sin(TAU * hz * t);
      const bell = Math.sin(TAU * hz * 2 * t) * 0.26 * Math.exp(-t * 7.5);
      const tine = Math.sin(TAU * hz * 3 * t) * 0.08 * Math.exp(-t * 16.0);
      const env =
        Math.min(1, t / 0.006) *
        Math.exp(-t * (2.6 / Math.max(0.5, durSec))) *
        (1 - smoothstep(t, durSec - 0.18, durSec));
      addWetPanned(startIdx + i, (fund + bell + tine) * env * voiceGain, pan, 0.25);
    }
  }
}

// Outro: Warm resolving Fmaj9 electric-piano chord bloom (f=768)
addWarmElectricChord(768, [65, 69, 72, 76, 79], 2.1, 0.14);

// ---------------------------------------------------------------------------
// 6. Varied, Restrained Transition & Organic Foley SFX (ZERO siren risers!)
// ---------------------------------------------------------------------------
function addSubImpact(cutFrame, gain = 0.56) {
  const startIdx = Math.round(f2t(cutFrame) * SAMPLE_RATE);
  const len = Math.round(0.58 * SAMPLE_RATE);
  let phase = 0;
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const freq = 34 + 66 * Math.exp(-t * 17);
    phase += (TAU * freq) / SAMPLE_RATE;
    const sub = Math.sin(phase) * Math.exp(-t * 5.2);
    const punch = Math.sin(TAU * 165 * t) * Math.exp(-t * 62) * 0.28;
    const env = Math.min(1, t / 0.002);
    const s = Math.tanh((sub + punch) * 1.1) * env * gain;
    addDry(startIdx + i, s, s);
  }
}

function addFilteredSwell(startFrame, endFrame, gain = 0.14) {
  const startIdx = Math.round(f2t(startFrame) * SAMPLE_RATE);
  const endIdx = Math.round(f2t(endFrame) * SAMPLE_RATE);
  const len = endIdx - startIdx;
  let hp = 0;
  let prev = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const p = i / len;
    const n = randBipolar();
    hp = 0.86 * (hp + n - prev);
    prev = n;
    const alpha = 0.02 + 0.32 * p * p;
    lp += alpha * (hp - lp);
    const env = smoothstep(p, 0, 0.25) * (1 - smoothstep(p, 0.92, 1.0)) * (0.2 + 0.8 * p * p);
    addDry(startIdx + i, lp * env * gain * 0.95, lp * env * gain * 1.05);
  }
}

function addAirShutter(cutFrame, panStart, panEnd, gain = 0.16, durSec = 0.22) {
  const startIdx = Math.round((f2t(cutFrame) - 0.04) * SAMPLE_RATE);
  const len = Math.round(durSec * SAMPLE_RATE);
  let hp = 0;
  let prev = 0;
  let lp = 0;
  for (let i = 0; i < len; i++) {
    const p = i / len;
    const n = randBipolar();
    hp = 0.84 * (hp + n - prev);
    prev = n;
    const bell = Math.sin(p * Math.PI);
    const alpha = 0.05 + 0.42 * bell * bell;
    lp += alpha * (hp - lp);
    const env = bell * bell;
    const pan = panStart + (panEnd - panStart) * p;
    addDryPanned(startIdx + i, lp * env * gain, pan);
  }
}

// Structural drops ONLY on major act boundaries (0, 96, 432, 768)
addSubImpact(0, 0.46);
addFilteredSwell(72, 96, 0.13);

addSubImpact(96, 0.56); // Act II Brand Drop
addAirShutter(96, -0.45, 0.45, 0.14, 0.24); // iris-expand

addAirShutter(192, 0.78, -0.78, 0.17, 0.20); // whip-slide-left (R -> L)
addAirShutter(312, -0.65, 0.65, 0.16, 0.20); // diagonal-shutter

addFilteredSwell(408, 432, 0.15);
addSubImpact(432, 0.62); // Act III Command GIS Peak
addAirShutter(432, 0.0, 0.0, 0.16, 0.26); // zoom-through

addAirShutter(552, -0.35, 0.35, 0.15, 0.20); // whip-slide-up
addAirShutter(672, 0.0, 0.0, 0.17, 0.22); // split-curtain

addSubImpact(768, 0.22); // Gentle CTA low warmth
addAirShutter(768, -0.25, 0.25, 0.09, 0.24); // shield-resolve

// ---------------------------------------------------------------------------
// 7. Soft Tactile UI Micro-SFX (Chord-tuned, -14..-18 dB under score)
// ---------------------------------------------------------------------------
function addSoftClick(frame, freqHz = 960, gain = 0.09, pan = 0) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.045 * SAMPLE_RATE);
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const env = Math.min(1, t / 0.001) * Math.exp(-t * 92);
    const s =
      (Math.sin(TAU * freqHz * t) * 0.72 + Math.sin(TAU * freqHz * 1.98 * t) * 0.22) *
      env *
      gain;
    addDryPanned(startIdx + i, s, pan);
  }
}

function addGlassChime(frame, midi, gain = 0.10, pan = 0, dur = 0.32, sendRatio = 0.55) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(dur * SAMPLE_RATE);
  const hz = midiToHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const env = Math.min(1, t / 0.0025) * Math.exp(-t * 9.5);
    const s = (Math.sin(TAU * hz * t) * 0.8 + Math.sin(TAU * hz * 2 * t) * 0.2) * env * gain;
    addWetPanned(startIdx + i, s, pan, sendRatio);
  }
}

function addMeshPing(frame, midi, pan = 0, gain = 0.14) {
  const startIdx = Math.round(f2t(frame) * SAMPLE_RATE);
  const len = Math.round(0.38 * SAMPLE_RATE);
  const hz = midiToHz(midi);
  for (let i = 0; i < len; i++) {
    const t = i / SAMPLE_RATE;
    const fm = Math.sin(TAU * hz * 2.0 * t) * Math.exp(-t * 32) * 0.9;
    const s =
      (Math.sin(TAU * hz * t + fm) * 0.82 + Math.sin(TAU * hz * 2 * t) * 0.16 * Math.exp(-t * 15)) *
      Math.min(1, t / 0.002) *
      Math.exp(-t * 8.5) *
      gain;
    addWetPanned(startIdx + i, s, pan, 0.65);
  }
}

// Brand Drop channel cards
addSoftClick(144, 880, 0.08, -0.25);
addSoftClick(156, 1020, 0.08, 0.25);

// Drag SOS confirm (f=240) + 5 emergency badge ticks aligned to FastFeatureScenes.tsx (48,57,66,75,84 local -> 240..276 global)
addSoftClick(240, 740, 0.10, 0);
addGlassChime(240, 77, 0.10, -0.15, 0.26);
addGlassChime(242, 84, 0.11, 0.15, 0.34);
addSoftClick(249, 860, 0.075, -0.35);
addSoftClick(258, 940, 0.075, -0.15);
addSoftClick(267, 1020, 0.075, 0.15);
addSoftClick(276, 1120, 0.08, 0.35);

// BLE Mesh 3 spatial hop pings (f=360, 384, 408)
addMeshPing(360, 81, -0.55, 0.14);
addMeshPing(384, 84, 0.0, 0.15);
addMeshPing(408, 86, 0.55, 0.16);

// Command GIS GPS lock & unit dispatch ticks
addGlassChime(468, 84, 0.09, -0.2, 0.22);
addGlassChime(470, 89, 0.10, 0.2, 0.28);
addSoftClick(492, 820, 0.08, -0.35);
addSoftClick(504, 920, 0.08, 0.0);
addSoftClick(516, 1040, 0.085, 0.35);

// Two-Way Replies 4 status confirmations + catalog lock
addSoftClick(576, 780, 0.085, -0.3);
addSoftClick(594, 880, 0.085, -0.1);
addSoftClick(612, 980, 0.085, 0.1);
addSoftClick(630, 1120, 0.095, 0.3);
addGlassChime(636, 84, 0.08, -0.15, 0.24);
addGlassChime(638, 88, 0.085, 0.15, 0.28);

// Readiness 3 steps
addSoftClick(684, 840, 0.085, -0.4);
addSoftClick(708, 960, 0.085, 0.0);
addSoftClick(732, 1100, 0.095, 0.4);

// CTA clean 2-note consonant resolve (C5 -> F5)
addGlassChime(792, 72, 0.09, -0.14, 0.75, 0.28);
addGlassChime(795, 77, 0.095, 0.14, 1.05, 0.28);

// ---------------------------------------------------------------------------
// 8. Tempo-Synced Ping-Pong Delay on Melodic Send Bus Only + Master Polish
// ---------------------------------------------------------------------------
// 150 BPM -> 1 beat = 400ms, 1 eighth note = 200ms (8820 samples)
const d8 = Math.round(0.200 * SAMPLE_RATE); // exact 8th note L->R
const d4 = Math.round(0.400 * SAMPLE_RATE); // exact quarter note R->L
const mixL = new Float64Array(TOTAL_SAMPLES);
const mixR = new Float64Array(TOTAL_SAMPLES);
let delLpL = 0;
let delLpR = 0;
const delAlpha = clamp((TAU * 2400) / SAMPLE_RATE, 0.05, 0.45);

for (let i = 0; i < TOTAL_SAMPLES; i++) {
  const tapR = i >= d8 ? sendL[i - d8] * 0.16 : 0;
  const tapL = i >= d4 ? sendR[i - d4] * 0.12 : 0;
  delLpL += delAlpha * (tapL - delLpL);
  delLpR += delAlpha * (tapR - delLpR);

  mixL[i] = dryL[i] + delLpL;
  mixR[i] = dryR[i] + delLpR;
}

// Micro 2ms start fade-in & smooth 35ms final end fade-out to zero
const fadeInSamples = Math.round(0.002 * SAMPLE_RATE);
const fadeOutSamples = Math.round(0.035 * SAMPLE_RATE);
for (let i = 0; i < fadeInSamples; i++) {
  const g = i / fadeInSamples;
  mixL[i] *= g;
  mixR[i] *= g;
}
for (let i = 0; i < fadeOutSamples; i++) {
  const idx = TOTAL_SAMPLES - 1 - i;
  const g = i / fadeOutSamples;
  mixL[idx] *= g;
  mixR[idx] *= g;
}

// Gentle soft saturation & normalization to -1.50 dBFS peak
let rawPeak = 0;
for (let i = 0; i < TOTAL_SAMPLES; i++) {
  mixL[i] = Math.tanh(mixL[i] * 0.90);
  mixR[i] = Math.tanh(mixR[i] * 0.90);
  const aL = Math.abs(mixL[i]);
  const aR = Math.abs(mixR[i]);
  if (aL > rawPeak) rawPeak = aL;
  if (aR > rawPeak) rawPeak = aR;
}

const TARGET_PEAK = 10 ** (-1.5 / 20);
const normScale = rawPeak > 0 ? TARGET_PEAK / rawPeak : 1;

// Build 44-byte WAV header + PCM16 interleaved data
const DATA_BYTES = TOTAL_SAMPLES * CHANNELS * 2;
const wavBuffer = Buffer.alloc(44 + DATA_BYTES);

wavBuffer.write('RIFF', 0);
wavBuffer.writeUInt32LE(36 + DATA_BYTES, 4);
wavBuffer.write('WAVE', 8);
wavBuffer.write('fmt ', 12);
wavBuffer.writeUInt32LE(16, 16);
wavBuffer.writeUInt16LE(1, 20);
wavBuffer.writeUInt16LE(CHANNELS, 22);
wavBuffer.writeUInt32LE(SAMPLE_RATE, 24);
wavBuffer.writeUInt32LE(SAMPLE_RATE * CHANNELS * 2, 28);
wavBuffer.writeUInt16LE(CHANNELS * 2, 32);
wavBuffer.writeUInt16LE(16, 34);
wavBuffer.write('data', 36);
wavBuffer.writeUInt32LE(DATA_BYTES, 40);

let maxAbsInt = 0;
let sumSq = 0;
let clippedCount = 0;

for (let i = 0; i < TOTAL_SAMPLES; i++) {
  const sL = Math.round(clamp(mixL[i] * normScale * 32767, -32766, 32766));
  const sR = Math.round(clamp(mixR[i] * normScale * 32767, -32766, 32766));

  wavBuffer.writeInt16LE(sL, 44 + i * 4);
  wavBuffer.writeInt16LE(sR, 44 + i * 4 + 2);

  const absL = Math.abs(sL);
  const absR = Math.abs(sR);
  if (absL > maxAbsInt) maxAbsInt = absL;
  if (absR > maxAbsInt) maxAbsInt = absR;
  if (absL >= 32767) clippedCount++;
  if (absR >= 32767) clippedCount++;

  const fL = sL / 32768;
  const fR = sR / 32768;
  sumSq += fL * fL + fR * fR;
}

mkdirSync(dirname(OUT_REMOTION), { recursive: true });
mkdirSync(dirname(OUT_BRANDING), { recursive: true });
writeFileSync(OUT_REMOTION, wavBuffer);
writeFileSync(OUT_BRANDING, wavBuffer);

// ---------------------------------------------------------------------------
// 9. Verification Readback + Per-Scene Dynamic Arc Stats
// ---------------------------------------------------------------------------
const bufRemotion = readFileSync(OUT_REMOTION);
const bufBranding = readFileSync(OUT_BRANDING);
const hashRemotion = createHash('sha256').update(bufRemotion).digest('hex');
const identicalBytes = Buffer.compare(bufRemotion, bufBranding) === 0;

const peakDbfs = 20 * Math.log10(maxAbsInt / 32768);
const rmsDbfs = 20 * Math.log10(Math.sqrt(sumSq / (TOTAL_SAMPLES * CHANNELS)));

const SCENES = [
  ['01 Cold Open', 0, 96],
  ['02 Brand Drop', 96, 192],
  ['03 Drag SOS', 192, 312],
  ['04 BLE Mesh (Breakdown)', 312, 432],
  ['05 Command GIS (Peak)', 432, 552],
  ['06 Two-Way Replies', 552, 672],
  ['07 Readiness Steps', 672, 768],
  ['08 CTA Closer', 768, 864],
];

console.log('=== AGAP FastPromo Soundtrack Verification ===');
console.log(`Format:        ${bufRemotion.toString('ascii', 0, 4)} / ${bufRemotion.toString('ascii', 8, 12)} PCM-${bufRemotion.readUInt16LE(34)}`);
console.log(`Sample Rate:   ${bufRemotion.readUInt32LE(24)} Hz | Channels: ${bufRemotion.readUInt16LE(22)}`);
console.log(`Duration:      ${DURATION_SEC.toFixed(2)}s (${TOTAL_FRAMES}f @ ${FPS}fps, ${BPM} BPM)`);
console.log(`Peak Level:    ${peakDbfs.toFixed(2)} dBFS (max |sample| = ${maxAbsInt})`);
console.log(`Overall RMS:   ${rmsDbfs.toFixed(2)} dBFS | Clipped: ${clippedCount}`);
console.log(`Byte Parity:   ${identicalBytes ? 'IDENTICAL' : 'MISMATCH'} | SHA-256: ${hashRemotion}`);
console.log('--- Per-Scene Dynamic Arc ---');
for (const [label, sf, ef] of SCENES) {
  const s0 = Math.round(f2t(sf) * SAMPLE_RATE);
  const s1 = Math.min(TOTAL_SAMPLES, Math.round(f2t(ef) * SAMPLE_RATE));
  let sceneSq = 0;
  for (let i = s0; i < s1; i++) {
    const l = bufRemotion.readInt16LE(44 + i * 4) / 32768;
    const r = bufRemotion.readInt16LE(44 + i * 4 + 2) / 32768;
    sceneSq += l * l + r * r;
  }
  const sceneRms = 20 * Math.log10(Math.sqrt(sceneSq / ((s1 - s0) * CHANNELS)));
  console.log(`  ${label.padEnd(26)} ${sceneRms.toFixed(2)} dBFS`);
}

if (!identicalBytes || clippedCount > 0 || bufRemotion.readUInt32LE(24) !== 44100 || bufRemotion.readUInt16LE(22) !== 2) {
  process.exitCode = 1;
}
