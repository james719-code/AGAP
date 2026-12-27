// Generates the small sound effects used by the marketing videos.
import {mkdirSync, writeFileSync} from 'node:fs';
import {fileURLToPath} from 'node:url';

const RATE = 44100;
const out = fileURLToPath(new URL('../../branding/audio/sfx/', import.meta.url));
mkdirSync(out, {recursive: true});

let seed = 7;
const noise = () => ((seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0) / 2147483648) - 1;
const tone = (hz, t) => Math.sin(2 * Math.PI * hz * t);

function write(name, seconds, sample) {
  const n = Math.round(seconds * RATE);
  const wav = Buffer.alloc(44 + n * 2);
  wav.write('RIFF', 0); wav.writeUInt32LE(36 + n * 2, 4); wav.write('WAVEfmt ', 8);
  wav.writeUInt32LE(16, 16); wav.writeUInt16LE(1, 20); wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(RATE, 24); wav.writeUInt32LE(RATE * 2, 28);
  wav.writeUInt16LE(2, 32); wav.writeUInt16LE(16, 34);
  wav.write('data', 36); wav.writeUInt32LE(n * 2, 40);
  for (let i = 0; i < n; i++) {
    const t = i / RATE;
    const edge = Math.min(1, t / 0.004, (seconds - t) / 0.02);
    wav.writeInt16LE(Math.round(Math.max(-1, Math.min(1, sample(t) * edge)) * 32000), 44 + i * 2);
  }
  writeFileSync(out + name + '.wav', wav);
}

write('pop', 0.16, (t) => tone(420 + 500 * Math.exp(-t * 40), t) * Math.exp(-t * 28) * 0.7);
write('hop', 0.45, (t) => (tone(880, t) + 0.5 * tone(1320, t)) * Math.exp(-t * 11) * 0.42);
write('fail', 0.34, (t) => (tone(196, t) + 0.4 * tone(208, t)) * (t % 0.17 < 0.11 ? 1 : 0.12) * 0.42);
write('thud', 0.7, (t) => tone(48 + 5 * Math.exp(-t * 18), t) * Math.exp(-t * 7) * 0.8 + noise() * Math.exp(-t * 26) * 0.25);
write('chime', 1.4, (t) => [659.25, 783.99, 1046.5].reduce((a, hz, i) => {
  const u = t - i * 0.09;
  return u < 0 ? a : a + tone(hz, u) * Math.exp(-u * 4) * 0.27;
}, 0));
