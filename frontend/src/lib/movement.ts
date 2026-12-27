import type { Incident } from '@/types/api';
import { hasUsableCoordinates, haversineMeters } from '@/lib/coordinates';
import { isIncidentDispatchable } from '@/lib/dispatchEligibility';

/** Mesh positions are at least a minute apart, so this allows for a few missed ones. */
export const MOVEMENT_STALE_MS = 5 * 60_000;
/** Longest gap between the two positions a direction is measured from. */
export const MOVEMENT_MAX_SPAN_MS = 10 * 60_000;
/** Shorter moves are never shown, however accurate the phone says it is. */
export const MOVEMENT_MIN_METERS = 30;
/** The move must also be this many times the combined GPS error of its two ends. */
export const MOVEMENT_ERROR_FACTOR = 2;
/** Worse or unknown accuracy is not used: a coarse fix being corrected looks like movement. */
export const MOVEMENT_MAX_ACCURACY_METERS = 100;
/** Online phones report every few seconds; closer positions replace each other. */
export const POSITION_MIN_GAP_MS = 30_000;
/** With the gap above, enough to cover MOVEMENT_MAX_SPAN_MS. */
export const MAX_POSITIONS = 21;
export const MAX_TRACKED_INCIDENTS = 500;

const DIRECTIONS = ['north', 'northeast', 'east', 'southeast', 'south', 'southwest', 'west', 'northwest'] as const;
export type Direction = typeof DIRECTIONS[number];

export interface TrackedPosition {
  latitude: number;
  longitude: number;
  accuracy: number;
  /** When the position was recorded, or when this browser first saw it. */
  time: number;
  /** The server's own time for the position, if it gave one. */
  serverTime: number | null;
}

export type PositionReport = Pick<Incident, 'latitude' | 'longitude' | 'gps_accuracy' | 'location_observed_at'>;

export interface Movement {
  direction: Direction;
  ageMs: number;
}

export function compassDirection(lat1: number, lon1: number, lat2: number, lon2: number): Direction {
  const radians = Math.PI / 180;
  const deltaLon = (lon2 - lon1) * radians;
  const y = Math.sin(deltaLon) * Math.cos(lat2 * radians);
  const x = Math.cos(lat1 * radians) * Math.sin(lat2 * radians)
    - Math.sin(lat1 * radians) * Math.cos(lat2 * radians) * Math.cos(deltaLon);
  const degrees = (Math.atan2(y, x) / radians + 360) % 360;
  return DIRECTIONS[Math.round(degrees / 45) % 8];
}

/** Returns the same array when the report adds nothing new. */
export function addPosition(
  history: readonly TrackedPosition[],
  report: PositionReport,
  seenAt: number,
): readonly TrackedPosition[] {
  const { latitude, longitude, gps_accuracy: accuracy } = report;
  if (!hasUsableCoordinates(latitude, longitude)) return history;
  if (!(accuracy > 0 && accuracy <= MOVEMENT_MAX_ACCURACY_METERS)) return history;

  const parsed = report.location_observed_at ? Date.parse(report.location_observed_at) : NaN;
  let serverTime = Number.isFinite(parsed) ? parsed : null;
  const last = history.at(-1);
  const isSameSpot = (position: TrackedPosition) => position.latitude === latitude && position.longitude === longitude;

  const newestServerTime = history.findLast((position) => position.serverTime !== null)?.serverTime ?? null;
  if (serverTime !== null && newestServerTime !== null) {
    if (serverTime < newestServerTime) return history;
    if (serverTime === newestServerTime) {
      if (history.some((position) => position.serverTime === serverTime && isSameSpot(position))) return history;
      // Live updates change the coordinates without the time, so this time is the old position's.
      serverTime = null;
    }
  }
  if (last && serverTime === null && isSameSpot(last)) return history;

  // A position cannot be newer than the moment it was seen, whatever the other clock says.
  let time = Math.min(serverTime ?? seenAt, seenAt);
  let earlier = history;
  if (last && time < last.time) {
    // The server only moves an incident forward, so arrival order wins over clock differences.
    if (serverTime !== null && last.serverTime === null) {
      earlier = history.map((position) => position.time > time ? { ...position, time } : position);
    } else {
      time = last.time;
    }
  }

  const previous = earlier.at(-2);
  const replacesLast = last && previous
    && earlier.at(-1)!.time - previous.time < POSITION_MIN_GAP_MS
    && (last.serverTime === null || serverTime !== null);
  return [...(replacesLast ? earlier.slice(0, -1) : earlier), { latitude, longitude, accuracy, time, serverTime }]
    .slice(-MAX_POSITIONS);
}

function clearlyApart(a: TrackedPosition, b: TrackedPosition): boolean {
  const needed = Math.max(MOVEMENT_MIN_METERS, MOVEMENT_ERROR_FACTOR * Math.hypot(a.accuracy, b.accuracy));
  return haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude) > needed;
}

/** The latest clear move, or null when there is none or it is too old. */
export function recentMovement(history: readonly TrackedPosition[], now: number): Movement | null {
  const newest = history.at(-1);
  if (!newest) return null;
  const startIndex = history.findLastIndex((position) => clearlyApart(position, newest));
  if (startIndex < 0) return null;
  const start = history[startIndex];
  if (newest.time - start.time > MOVEMENT_MAX_SPAN_MS) return null;

  // Age runs from arrival, so someone who stopped but keeps reporting does not look as if still moving.
  const arrived = history.slice(startIndex + 1).find((position) => !clearlyApart(position, newest)) ?? newest;
  const ageMs = Math.max(0, now - arrived.time);
  if (ageMs > MOVEMENT_STALE_MS) return null;
  return { direction: compassDirection(start.latitude, start.longitude, newest.latitude, newest.longitude), ageMs };
}

export function movementLabel(history: readonly TrackedPosition[], now: number): string | null {
  const movement = recentMovement(history, now);
  if (!movement) return null;
  const minutes = Math.floor(movement.ageMs / 60_000);
  return `Moving ${movement.direction} · ${minutes < 1 ? 'just now' : `${minutes} min ago`}`;
}

/** Updates the histories in place and forgets closed incidents. Returns whether anything changed. */
export function trackIncidents(
  histories: Map<number, readonly TrackedPosition[]>,
  incidents: readonly Incident[],
  seenAt: number,
): boolean {
  let changed = false;
  for (const incident of incidents) {
    if (!isIncidentDispatchable(incident)) {
      changed = histories.delete(incident.id) || changed;
      continue;
    }
    const before = histories.get(incident.id) ?? [];
    const after = addPosition(before, incident, seenAt);
    if (after === before) continue;
    // Re-inserting keeps the most recently updated incidents when the limit is reached.
    histories.delete(incident.id);
    histories.set(incident.id, after);
    changed = true;
  }
  for (const id of histories.keys()) {
    if (histories.size <= MAX_TRACKED_INCIDENTS) break;
    histories.delete(id);
  }
  return changed;
}
