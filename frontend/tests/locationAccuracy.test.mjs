import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import ts from 'typescript';

const toUrl = (code) => `data:text/javascript;base64,${Buffer.from(code).toString('base64')}`;
const read = (path) => readFile(new URL(`../src/${path}`, import.meta.url), 'utf8');
const compile = (source) => ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2023 },
}).outputText;

const coordinatesUrl = toUrl(compile(await read('lib/coordinates.ts')));
const catalogUrl = toUrl(`export default ${await read('assets/data/barangays.json')}`);
const { formatCoordinates, hasUsableCoordinates, haversineMeters, formatGpsAccuracy } = await import(coordinatesUrl);
const { formatTargetLocation } = await import(toUrl(compile(await read('lib/targetIdFormatter.ts'))
  .replace('@/lib/coordinates', coordinatesUrl).replace('@/assets/data/barangays.json', catalogUrl)));

const relayed = 'BLE-BLE-BLE-BLE::0123456789ab';

test('a relayed incident near a catalogued barangay is labelled approximate', () => {
  const location = formatTargetLocation(relayed, 13.1392, 123.7439);
  assert.match(location.readable, /Em's Barrio/i);
  assert.match(location.subText, /Approximate nearest barangay/);
});

test('an incident outside the catalog is never given a Legazpi barangay', () => {
  const location = formatTargetLocation(relayed, 13.6218, 123.1948);
  assert.equal(location.readable, 'Near 13.62180, 123.19480');
  assert.doesNotMatch(location.subText, /Approximate/);
});

test('an incident without coordinates says so', () => {
  assert.equal(formatTargetLocation(relayed, 0, 0).readable, 'Location unavailable');
  assert.equal(formatTargetLocation('BLE_P2P', undefined, undefined).readable, 'Location unavailable');
});

test('coded targets still resolve from the catalog', () => {
  assert.match(formatTargetLocation('05-05-12-01-04::node', 13.6, 123.2).subText, /Catalog location/);
});

test('a report sent without a location shows words, not 0,0', () => {
  assert.equal(formatCoordinates(null, null), 'Location unavailable');
  assert.equal(formatCoordinates(0, 0), 'Location unavailable');
  assert.equal(formatCoordinates(13.1391, 123.7438, 4), '13.1391, 123.7438');
});

test('0,0 is not a usable position and unknown accuracy is not shown as perfect', () => {
  assert.equal(hasUsableCoordinates(0, 0), false);
  assert.equal(hasUsableCoordinates(13.1, 123.7), true);
  assert.equal(hasUsableCoordinates(91, 0), false);
  assert.equal(formatGpsAccuracy(0), 'Not reported');
  assert.equal(formatGpsAccuracy(7.2), 'Within 8 m');
  assert.ok(Math.abs(haversineMeters(13, 123, 14, 123) - 111_195) < 10);
});
