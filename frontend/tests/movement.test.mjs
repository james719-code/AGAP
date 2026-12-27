import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';
import ts from 'typescript';

const toUrl = (code) => `data:text/javascript;base64,${Buffer.from(code).toString('base64')}`;
const compile = async (path) => ts.transpileModule(await readFile(new URL(`../src/${path}`, import.meta.url), 'utf8'), {
  compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2023 },
}).outputText;

const eligibilityUrl = toUrl((await compile('lib/dispatchEligibility.ts'))
  .replace('@/lib/responderStatus', toUrl(await compile('lib/responderStatus.ts'))));
const {
  addPosition, compassDirection, movementLabel, recentMovement, trackIncidents,
  MAX_POSITIONS, MAX_TRACKED_INCIDENTS, MOVEMENT_MAX_SPAN_MS, MOVEMENT_STALE_MS,
} = await import(toUrl((await compile('lib/movement.ts'))
  .replace('@/lib/coordinates', toUrl(await compile('lib/coordinates.ts')))
  .replace('@/lib/dispatchEligibility', eligibilityUrl)));

const MINUTE = 60_000;
const START = Date.parse('2026-01-01T00:00:00Z');
const BASE = [13.1391, 123.7438];
const METERS_PER_DEGREE = 111_195;

/** A report from a phone this many metres north and east of the start. */
const at = (north, east, minute, extra = {}) => ({
  latitude: BASE[0] + north / METERS_PER_DEGREE,
  longitude: BASE[1] + east / (METERS_PER_DEGREE * Math.cos(BASE[0] * Math.PI / 180)),
  gps_accuracy: 10,
  location_observed_at: minute === null ? null : new Date(START + minute * MINUTE).toISOString(),
  ...extra,
});
const build = (reports, seenMinute = 60) =>
  reports.reduce((history, report) => addPosition(history, report, START + seenMinute * MINUTE), []);
const direction = (history, minute) => recentMovement(history, START + minute * MINUTE)?.direction ?? null;

test('each of the eight directions is named', () => {
  const moves = { north: [1, 0], northeast: [1, 1], east: [0, 1], southeast: [-1, 1], south: [-1, 0], southwest: [-1, -1], west: [0, -1], northwest: [1, -1] };
  for (const [name, [north, east]] of Object.entries(moves)) {
    assert.equal(direction(build([at(0, 0, 0), at(north * 80, east * 80, 1)]), 1), name);
  }
});

test('both sides of 0/360 degrees are north, and the date line is crossed the short way', () => {
  assert.equal(compassDirection(13, 123, 13.01, 123.0005), 'north');
  assert.equal(compassDirection(13, 123, 13.01, 122.9995), 'north');
  assert.equal(compassDirection(0, 179.999, 0, -179.999), 'east');
});

test('the label gives the direction and its age', () => {
  const history = build([at(0, 0, 0), at(60, 60, 1)]);
  assert.equal(movementLabel(history, START + 1.5 * MINUTE), 'Moving northeast · just now');
  assert.equal(movementLabel(history, START + 3 * MINUTE), 'Moving northeast · 2 min ago');
});

test('jitter while still is not movement', () => {
  const jitter = [[0, 0], [12, -8], [-9, 11], [14, 6], [-6, -12]].map(([n, e], i) => at(n, e, i));
  assert.equal(direction(build(jitter), 4), null);
  assert.equal(direction(build([at(0, 0, 0, { gps_accuracy: 40 }), at(80, 0, 1, { gps_accuracy: 40 })]), 1), null);
});

test('unknown or coarse accuracy never gives a direction', () => {
  for (const gps_accuracy of [0, 254, null, undefined]) {
    assert.equal(direction(build([at(0, 0, 0, { gps_accuracy }), at(2000, 0, 1)]), 1), null);
    assert.equal(direction(build([at(0, 0, 0), at(2000, 0, 1, { gps_accuracy })]), 1), null);
  }
});

test('an old move, or one measured over too long, is not shown', () => {
  const history = build([at(0, 0, 0), at(80, 0, 1)]);
  assert.ok(recentMovement(history, START + MINUTE + MOVEMENT_STALE_MS));
  assert.equal(recentMovement(history, START + MINUTE + MOVEMENT_STALE_MS + 1), null);
  const span = MOVEMENT_MAX_SPAN_MS / MINUTE + 1;
  assert.equal(direction(build([at(0, 0, 0), at(80, 0, span)]), span), null);
});

test('someone who stopped but keeps reporting goes stale', () => {
  const history = build([at(0, 0, 0), at(80, 0, 1), at(82, 3, 2), at(79, -2, 4), at(81, 1, 7)]);
  assert.equal(direction(history, 7), null);
});

test('a turn is followed', () => {
  assert.equal(direction(build([at(0, 0, 0), at(80, 0, 1), at(80, 80, 2)]), 2), 'east');
});

test('duplicates and older positions change nothing', () => {
  const history = build([at(0, 0, 1), at(80, 0, 2)]);
  assert.equal(addPosition(history, at(80, 0, 2), START + 9 * MINUTE), history);
  assert.equal(addPosition(history, at(0, 0, 1), START + 9 * MINUTE), history);
  assert.equal(addPosition(history, at(-300, 0, 0), START + 9 * MINUTE), history);
});

test('0,0 is not a position', () => {
  const history = build([at(0, 0, 0)]);
  assert.equal(addPosition(history, at(0, 0, 1, { latitude: 0, longitude: 0 }), START + MINUTE), history);
});

test('without a server time, the time the browser saw the change is used', () => {
  let history = addPosition([], at(0, 0, null), START);
  assert.equal(addPosition(history, at(0, 0, null), START + MINUTE), history);
  history = addPosition(history, at(80, 0, null), START + 2 * MINUTE);
  assert.equal(movementLabel(history, START + 3 * MINUTE), 'Moving north · 1 min ago');
});

test('a position recorded before the browser opened still comes after the SOS position', () => {
  let history = addPosition([], at(0, 0, null), START + 5 * MINUTE);
  history = addPosition(history, at(80, 0, 4), START + 6 * MINUTE);
  assert.equal(movementLabel(history, START + 6 * MINUTE), 'Moving north · 2 min ago');
});

test('new coordinates with an unchanged server time are timed by the browser', () => {
  let history = addPosition([], at(0, 0, 0), START);
  history = addPosition(history, at(80, 0, 0), START + 2 * MINUTE);
  assert.equal(movementLabel(history, START + 2 * MINUTE), 'Moving north · just now');
  assert.equal(addPosition(history, at(0, 0, 0), START + 3 * MINUTE), history);
});

test('a server clock ahead of the browser cannot keep a direction fresh', () => {
  let history = addPosition([], at(0, 0, 30), START);
  history = addPosition(history, at(80, 0, 31), START + MINUTE);
  assert.equal(direction(history, 1), 'north');
  assert.equal(direction(history, 7), null);
});

test('updates every five seconds show a walk and stay bounded', () => {
  let history = [];
  for (let second = 0; second <= 1800; second += 5) {
    history = addPosition(history, at(second * 1.2, 0, second / 60), START + second * 1000);
    assert.ok(history.length <= MAX_POSITIONS);
  }
  assert.equal(direction(history, 30), 'north');
});

test('closed incidents are forgotten and the number tracked is bounded', () => {
  const histories = new Map();
  const incident = (id, status = 'RECEIVED') => ({ id, status, ...at(0, 0, 0) });
  assert.equal(trackIncidents(histories, [incident(1)], START), true);
  assert.equal(trackIncidents(histories, [incident(1)], START), false);
  trackIncidents(histories, [incident(1, 'RESOLVED')], START);
  assert.equal(histories.size, 0);
  trackIncidents(histories, Array.from({ length: MAX_TRACKED_INCIDENTS + 5 }, (_, id) => incident(id)), START);
  assert.equal(histories.size, MAX_TRACKED_INCIDENTS);
  assert.equal(histories.has(0), false);
});
