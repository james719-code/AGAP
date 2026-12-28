import {
  armInput, armReply, batchSize, endedReply, logFailure, missedDescription, runBudgetMs, submitMissed, timerAction, timerChange,
  timerReply, timersPath,
} from './check-ins.mjs';
import { eq } from './firestore-auth.mjs';
import { acceptReport, emergencyTypes } from './firestore-mobile.mjs';
import { HttpError, now, readBody } from './http.mjs';

// Same behaviour as check-ins.mjs, which explains the RAISING state.
const table = 'check_in_timers';
const worker = 'check-in-timers';
const lastRun = async (db) => (await db.get('check_in_worker', worker))?.last_run_at;

/** The incident an SOS with these IDs already made, for example sent by the phone itself. */
async function sentIncident(tx, { report_uuid: uuid, transport_token: token }) {
  const packet = await tx.find('mesh_packets', [eq('packet_uuid', token)]);
  return packet?.incident_id ?? (await tx.find('incidents', [eq('packet_hash', token)]))?.id
    ?? (await tx.find('incidents', [eq('incident_uuid', uuid)]))?.id;
}

async function raise(db, timer) {
  const user = await db.get('users', timer.user_id);
  if (!user) return;
  const report = await submitMissed(timer, user, emergencyTypes(db), (input) => acceptReport(db, input));
  const text = missedDescription(timer, user.account_status);
  await db.transaction(async (tx) => {
    const stamp = now();
    const current = await tx.get(table, timer.id);
    const incident = await tx.get('incidents', report.incident_id);
    const stored = await tx.get('incident_reports', report.id);
    if (stored && !stored.description) await tx.update('incident_reports', stored, { description: text });
    if (incident && !incident.description) await tx.update('incidents', incident, { description: text, updated_at: stamp });
    if (current?.status === 'RAISING') await tx.update(table, current, { status: 'RAISED', incident_id: report.incident_id, closed_at: stamp, updated_at: stamp });
  });
}

const claim = (db, timer) => db.transaction(async (tx) => {
  const current = await tx.get(table, timer.id);
  if (current?.status !== 'ARMED' || current.raise_at > now()) return null;
  return tx.update(table, current, { status: 'RAISING', updated_at: now() });
});

export async function runFirestoreCheckIns(db) {
  const started = Date.now();
  const result = { raised: 0, failed: 0 };
  const attempt = async (timer) => {
    try {
      const claimed = timer.status === 'ARMED' ? await claim(db, timer) : timer;
      if (!claimed) return;
      await raise(db, claimed);
      result.raised++;
    } catch (error) {
      result.failed++;
      logFailure(timer, error);
    }
  };
  // New alerts first, so that one that keeps failing cannot hold them up.
  let due;
  do {
    due = await db.list(table, { where: [eq('status', 'ARMED'), ['raise_at', '<=', now()]], order: [['raise_at', 'asc']], limit: batchSize });
    for (const timer of due) await attempt(timer);
  } while (due.length === batchSize && !result.failed && Date.now() - started < runBudgetMs);
  for (const timer of await db.list(table, { where: [eq('status', 'RAISING')], limit: batchSize })) await attempt(timer);
  if (!result.failed) {
    await db.transaction(async (tx) => {
      const last = await tx.get('check_in_worker', worker);
      if (last) await tx.update('check_in_worker', last, { last_run_at: now() });
      else await tx.insert('check_in_worker', { name: worker, last_run_at: now() });
    });
  }
  return result;
}

async function arm(db, body, user) {
  const timer = await armInput(body, user, emergencyTypes(db));
  const { created, mine } = await db.transaction(async (tx) => {
    const byUuid = await tx.find(table, [eq('report_uuid', timer.report_uuid)]);
    const byToken = await tx.find(table, [eq('transport_token', timer.transport_token)]);
    const current = await tx.find(table, [eq('user_id', user.id), ['status', 'in', ['ARMED', 'RAISING']]]);
    const mine = [byUuid, current].filter((row) => row?.user_id === user.id);
    const used = byUuid || byToken || current || await sentIncident(tx, timer) ||
      await tx.find('incident_reports', [eq('transport_token', timer.transport_token)]) ||
      await tx.find('incident_reports', [eq('report_uuid', timer.report_uuid)]);
    if (used) return { created: false, mine };
    return { created: true, mine: [await tx.insert(table, timer)] };
  });
  return armReply(timer, mine, created, await lastRun(db));
}

async function change(db, { uuid, action }, body, user) {
  let timer = await db.transaction(async (tx) => {
    const row = await tx.find(table, [eq('report_uuid', uuid)]);
    if (row?.user_id !== user.id) throw new HttpError(404, 'Check-in timer not found');
    if (row.status !== 'ARMED') return row;
    const values = timerChange(action, body, row);
    if (await sentIncident(tx, row)) return tx.update(table, row, { status: 'RAISING', updated_at: now() });
    return values ? tx.update(table, row, { ...values, updated_at: now() }) : row;
  });
  if (timer.status === 'ARMED') return timerReply(timer, await lastRun(db));
  if (timer.status === 'RAISING') {
    try {
      await raise(db, timer);
      timer = await db.get(table, timer.id) ?? timer;
    } catch (error) {
      logFailure(timer, error); // The worker finishes it.
    }
  }
  return endedReply(timer, action, await lastRun(db));
}

export async function firestoreCheckIns(path, request, db, user) {
  if (path !== timersPath && !path.startsWith(`${timersPath}/`)) return;
  if (path === timersPath && request.method === 'POST') return arm(db, await readBody(request), user);
  if (path === timersPath && request.method === 'GET') {
    const [latest] = await db.list(table, { where: [eq('user_id', user.id)], order: [['id', 'desc']], limit: 1 });
    return timerReply(latest, await lastRun(db));
  }
  const target = timerAction(path, request.method);
  if (!target) throw new HttpError(404, 'Endpoint not found');
  return change(db, target, request.method === 'PUT' ? await readBody(request) : {}, user);
}
