import { deny, isCitizen } from './access.mjs';
import { date } from './incidents.mjs';
import { acceptReport, emergencyTypes, reportInput, reportKey, reportedType } from './mobile.mjs';
import { HttpError, first, json, marks, now, number, query, readBody, rows, string } from './http.mjs';

const minute = 60_000;
export const graceMs = 5 * minute;
const longestMs = 24 * 60 * minute;
const clockAllowanceMs = 5 * minute;
// The worker runs every minute. After this long without a finished run, clients must not rely on it.
const workerSilenceMs = 5 * minute;
export const batchSize = 50;
export const runBudgetMs = 8000;
export const timersPath = '/check-in-timers';
/** Outside /api/v1, so the public gateway never forwards a client to it. */
export const workerPath = '/internal/check-in-timers/run';
const active = "'ARMED','RAISING'";
const later = (time, ms) => new Date(Date.parse(time) + ms).toISOString();

export async function workerRoute(request, gatewaySecret, run) {
  // createHttpHandler has compared the secret. Without a configured one there is nothing to trust.
  if (!gatewaySecret) throw new HttpError(404, 'Endpoint not found');
  if (request.method !== 'POST') throw new HttpError(405, 'Use POST for this endpoint');
  const result = await run();
  return json(result, result.failed ? 500 : 200);
}

// A time without a zone would be read as UTC, eight hours away from what the person meant.
function instant(value, field) {
  if (typeof value !== 'string' || !/(Z|[+-]\d\d:\d\d)$/i.test(value)) throw new HttpError(400, `${field} must include a time zone`);
  return date(value, field);
}

function dueTime(value) {
  const due = instant(value, 'due_at');
  const ahead = Date.parse(due) - Date.now();
  if (ahead <= 0) throw new HttpError(400, 'due_at must be in the future');
  if (ahead > longestMs + clockAllowanceMs) throw new HttpError(400, 'due_at must be within 24 hours');
  return due;
}

function position(body) {
  if (body.latitude == null && body.longitude == null) return null;
  const latitude = number(body.latitude, 'latitude', -90, 90);
  const longitude = number(body.longitude, 'longitude', -180, 180);
  const accuracy = body.gps_accuracy_meters == null ? null : number(body.gps_accuracy_meters, 'gps_accuracy_meters', 0, 100000);
  const observed = body.location_observed_at == null ? now() : instant(body.location_observed_at, 'location_observed_at');
  // 0,0 is what a phone reports when it has no position.
  if (latitude === 0 && longitude === 0) return null;
  // A future time would block every later position.
  return { latitude, longitude, gps_accuracy_meters: accuracy, location_observed_at: observed > now() ? now() : observed };
}

export async function armInput(body, user, listTypes) {
  if (!isCitizen(user)) deny('Only citizens can set a check-in timer');
  const due = dueTime(body.due_at);
  return {
    user_id: user.id, report_uuid: reportKey(body.report_uuid, 'report_uuid'), transport_token: reportKey(body.transport_token, 'transport_token'),
    emergency_type: (await reportedType(body.emergency_type, listTypes)).code,
    note: body.note == null ? '' : string(body.note, 'note', 500, true), due_at: due, raise_at: later(due, graceMs),
    ...(position(body) ?? { latitude: null, longitude: null, gps_accuracy_meters: null, location_observed_at: null }),
  };
}

/** The change an owner asks for on an armed timer. Null when a retry or older position changes nothing. */
export function timerChange(action, body, timer) {
  if (action === 'check-in' || action === 'cancel') {
    // A timer that ended well no longer needs the person's position or note.
    return { status: action === 'cancel' ? 'CANCELLED' : 'CHECKED_IN', closed_at: now(), note: '',
      latitude: null, longitude: null, gps_accuracy_meters: null, location_observed_at: null };
  }
  if (action === 'extend') {
    const due = dueTime(body.due_at);
    if (due < timer.due_at) throw new HttpError(400, 'due_at must not be earlier than the current time');
    return due === timer.due_at ? null : { due_at: due, raise_at: later(due, graceMs) };
  }
  const place = position(body);
  if (!place) throw new HttpError(400, 'A position is required');
  return timer.location_observed_at != null && timer.location_observed_at >= place.location_observed_at ? null : place;
}

export function timerAction(path, method) {
  const match = path.match(/^\/check-in-timers\/([^/]+)\/(check-in|cancel|extend|location)$/);
  if (!match) return null;
  const expected = ['check-in', 'cancel'].includes(match[2]) ? 'POST' : 'PUT';
  if (method !== expected) throw new HttpError(405, `Use ${expected} for this endpoint`);
  return { uuid: reportKey(match[1], 'report_uuid'), action: match[2] };
}

export function timerReply(timer, lastRun, status = 200, problem = null) {
  const view = timer && {
    report_uuid: timer.report_uuid, transport_token: timer.transport_token,
    status: timer.status === 'RAISING' ? 'RAISED' : timer.status,
    due_at: timer.due_at, raise_at: timer.raise_at, emergency_type: timer.emergency_type, note: timer.note,
    latitude: timer.latitude, longitude: timer.longitude, gps_accuracy_meters: timer.gps_accuracy_meters,
    location_observed_at: timer.location_observed_at, incident_id: timer.incident_id,
    created_at: timer.created_at, closed_at: timer.closed_at,
  };
  return json({
    ...problem, timer: view ?? null,
    server_timer: { running: lastRun != null && Date.now() - Date.parse(lastRun) < workerSilenceMs, last_run_at: lastRun ?? null },
    grace_seconds: graceMs / 1000, server_time: now(),
  }, status);
}

export const problems = {
  active: { code: 'TIMER_ACTIVE', error: 'Another check-in timer is already set' },
  used: { code: 'IDS_IN_USE', error: 'Use a new report_uuid and transport_token' },
  raised: { code: 'SOS_ALREADY_RAISED', error: 'The SOS was already sent. Responders have not been told you are safe.' },
  closed: { code: 'TIMER_CLOSED', error: 'This check-in timer has already ended' },
};

/** Answers a change that found the timer no longer armed. */
export function endedReply(timer, action, lastRun) {
  if (['RAISING', 'RAISED'].includes(timer.status)) return timerReply(timer, lastRun, 409, problems.raised);
  if (['check-in', 'cancel'].includes(action)) return timerReply(timer, lastRun);
  return timerReply(timer, lastRun, 409, problems.closed);
}

const philippineTime = (time) => `${later(time, 8 * 60 * minute).slice(0, 16).replace('T', ' ')} (Philippine time)`;

export function missedDescription(timer, accountStatus) {
  return [
    `Missed check-in. The person did not check in by ${philippineTime(timer.due_at)}.`,
    timer.note && `Note: ${timer.note}`,
    timer.location_observed_at ? `Last position recorded ${philippineTime(timer.location_observed_at)}.` : 'No position was available.',
    accountStatus !== 'APPROVED' && 'The account was no longer approved when the timer ran out, so the person may not have been able to check in.',
  ].filter(Boolean).join(' ');
}

/** The timer's SOS as a normal citizen report. */
async function missedReport(timer, user, listTypes, spareIds) {
  // Used only if another account already holds the timer's IDs. Still the same on every retry.
  const spare = (value) => spareIds ? `${value.slice(0, 100)}-check-in` : value;
  // The type may have been deleted since the timer was set. The SOS then gives its code as the name.
  const withOwn = async () => [...await listTypes(), { code: timer.emergency_type, name: timer.emergency_type }];
  const input = await reportInput({
    report_uuid: spare(timer.report_uuid), transport_token: spare(timer.transport_token), submission_type: 'CHECK_IN_TIMER',
    emergency_type: timer.emergency_type, description: missedDescription(timer, user.account_status),
    location_source: timer.latitude == null ? 'UNKNOWN' : 'GPS', latitude: timer.latitude, longitude: timer.longitude,
    gps_accuracy_meters: timer.gps_accuracy_meters, origin_channel: 'ONLINE',
  }, { id: user.id, role: 'CITIZEN', device_id: user.device_id }, withOwn);
  input.packet.positionAt = timer.location_observed_at;
  return input;
}

export async function submitMissed(timer, user, listTypes, accept) {
  try {
    return await accept(await missedReport(timer, user, listTypes, false));
  } catch (error) {
    if (!(error instanceof HttpError && error.status === 403)) throw error;
    return accept(await missedReport(timer, user, listTypes, true));
  }
}

export function logFailure(timer, error) {
  console.error('AGAP check-in timer could not raise its SOS', timer.id, error.code || error.status || error.name);
}

// The phone may already have sent this SOS itself, online or through a relay.
const sent = `(EXISTS (SELECT 1 FROM incidents i WHERE i.packet_hash = check_in_timers.transport_token
    OR i.incident_uuid = check_in_timers.report_uuid)
  OR EXISTS (SELECT 1 FROM mesh_packets p WHERE p.packet_uuid = check_in_timers.transport_token AND p.incident_id IS NOT NULL))`;

const lastRun = async (db) => (await first(db, "SELECT last_run_at FROM check_in_worker WHERE name = 'check-in-timers'"))?.last_run_at;
const owned = (db, uuid, user) => first(db, 'SELECT * FROM check_in_timers WHERE report_uuid = ? AND user_id = ?', [uuid, user.id]);

/**
 * Sends a claimed (RAISING) timer's SOS. Safe to repeat and to run twice at once: the report
 * IDs allow one incident, and the timer stays RAISING until the incident is stored.
 */
async function raise(db, timer) {
  const user = await first(db, 'SELECT id, device_id, account_status FROM users WHERE id = ?', [timer.user_id]);
  if (!user) return;
  const report = await submitMissed(timer, user, emergencyTypes(db), (input) => acceptReport(db, input));
  const text = missedDescription(timer, user.account_status);
  const stamp = now();
  await db.batch([
    // An SOS the phone sent first may carry no explanation.
    { sql: "UPDATE incident_reports SET description = ? WHERE id = ? AND COALESCE(description, '') = ''", args: [text, report.id] },
    { sql: "UPDATE incidents SET description = ?, updated_at = ? WHERE id = ? AND description = ''", args: [text, stamp, report.incident_id] },
    { sql: `UPDATE check_in_timers SET status = 'RAISED', incident_id = ?, closed_at = ?, updated_at = ?
      WHERE id = ? AND status = 'RAISING'`, args: [report.incident_id, stamp, stamp, timer.id] },
  ], 'write');
}

/** Raises an SOS for every timer whose grace period has passed, and finishes any left halfway. */
export async function runCheckIns(db) {
  const started = Date.now();
  const result = { raised: 0, failed: 0 };
  let due;
  do {
    due = await rows(db, `SELECT * FROM check_in_timers WHERE status = 'RAISING' OR (status = 'ARMED' AND raise_at <= ?)
      ORDER BY updated_at, id LIMIT ${batchSize}`, [now()]);
    for (const timer of due) {
      try {
        if (timer.status === 'ARMED') {
          // One statement decides between this and a check-in or extension arriving now.
          const claim = await query(db, `UPDATE check_in_timers SET status = 'RAISING', updated_at = ?
            WHERE id = ? AND status = 'ARMED' AND raise_at <= ?`, [now(), timer.id, now()]);
          if (!claim.rowsAffected) continue;
        }
        await raise(db, timer);
        result.raised++;
      } catch (error) {
        result.failed++;
        logFailure(timer, error);
        // Move it behind the others so that it cannot hold them up.
        await query(db, 'UPDATE check_in_timers SET updated_at = ? WHERE id = ?', [now(), timer.id]).catch(() => {});
      }
    }
  } while (due.length === batchSize && !result.failed && Date.now() - started < runBudgetMs);
  if (!result.failed) {
    await query(db, `INSERT INTO check_in_worker (name, last_run_at) VALUES ('check-in-timers', ?)
      ON CONFLICT(name) DO UPDATE SET last_run_at = excluded.last_run_at`, [now()]);
  }
  return result;
}

async function arm(db, body, user) {
  const timer = await armInput(body, user, emergencyTypes(db));
  const columns = Object.keys(timer);
  const values = Object.values(timer);
  const { report_uuid: uuid, transport_token: token } = timer;
  const [inserted, found] = await db.batch([
    { sql: `INSERT INTO check_in_timers (${columns.join(', ')}) SELECT ${marks(values)}
      WHERE NOT EXISTS (SELECT 1 FROM incidents WHERE packet_hash = ? OR incident_uuid = ?)
      AND NOT EXISTS (SELECT 1 FROM incident_reports WHERE transport_token = ? OR report_uuid = ?)
      AND NOT EXISTS (SELECT 1 FROM mesh_packets WHERE packet_uuid = ? AND incident_id IS NOT NULL)
      ON CONFLICT DO NOTHING`, args: [...values, token, uuid, token, uuid, token] },
    { sql: `SELECT * FROM check_in_timers WHERE user_id = ? AND (report_uuid = ? OR status IN (${active}))`, args: [user.id, uuid] },
  ], 'write');
  return armReply(timer, found.rows, inserted.rowsAffected > 0, await lastRun(db));
}

/** `mine` holds the caller's timer with these IDs and their active timer, if any. */
export function armReply(timer, mine, created, last) {
  const same = mine.find((row) => row.report_uuid === timer.report_uuid && row.transport_token === timer.transport_token);
  if (created) return timerReply(same, last, 201);
  if (same) return same.status === 'ARMED' ? timerReply(same, last)
    : timerReply(same, last, 409, ['RAISING', 'RAISED'].includes(same.status) ? problems.raised : problems.closed);
  const current = mine.find((row) => ['ARMED', 'RAISING'].includes(row.status));
  return timerReply(current, last, 409, current ? problems.active : problems.used);
}

async function change(db, { uuid, action }, body, user) {
  let timer = await owned(db, uuid, user);
  if (!timer) throw new HttpError(404, 'Check-in timer not found');
  if (timer.status === 'ARMED') {
    const values = timerChange(action, body, timer);
    const updates = Object.entries({ ...values, updated_at: now() });
    // Positions may arrive out of order.
    const newer = action === 'location' && values;
    const [, , result] = await db.batch([
      { sql: `UPDATE check_in_timers SET status = 'RAISING', updated_at = ? WHERE id = ? AND status = 'ARMED' AND ${sent}`, args: [now(), timer.id] },
      { sql: `UPDATE check_in_timers SET ${updates.map(([field]) => `${field} = ?`).join(', ')} WHERE id = ? AND status = 'ARMED'
        ${newer ? 'AND (location_observed_at IS NULL OR location_observed_at < ?)' : ''}`,
        args: [...updates.map(([, value]) => value), timer.id, ...(newer ? [values.location_observed_at] : [])] },
      { sql: 'SELECT * FROM check_in_timers WHERE id = ?', args: [timer.id] },
    ], 'write');
    timer = result.rows[0];
    if (timer.status === 'ARMED') return timerReply(timer, await lastRun(db));
  }
  if (timer.status === 'RAISING') {
    try {
      await raise(db, timer);
      timer = await owned(db, uuid, user) ?? timer;
    } catch (error) {
      logFailure(timer, error); // The worker finishes it.
    }
  }
  return endedReply(timer, action, await lastRun(db));
}

export async function checkInRoute(path, request, db, user) {
  if (path !== timersPath && !path.startsWith(`${timersPath}/`)) return;
  if (path === timersPath && request.method === 'POST') return arm(db, await readBody(request), user);
  if (path === timersPath && request.method === 'GET') {
    return timerReply(await first(db, 'SELECT * FROM check_in_timers WHERE user_id = ? ORDER BY id DESC LIMIT 1', [user.id]), await lastRun(db));
  }
  const target = timerAction(path, request.method);
  if (!target) throw new HttpError(404, 'Endpoint not found');
  return change(db, target, request.method === 'PUT' ? await readBody(request) : {}, user);
}
