import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import { PGlite } from '@electric-sql/pglite';
import { Firestore } from '@google-cloud/firestore';
import { createGateway } from '../cloudflare/gateway.mjs';
import { sendWorkerRun } from '../cloudflare/scheduler.mjs';
import { createApi } from '../shared/api.mjs';
import { runCheckIns, workerPath } from '../shared/check-ins.mjs';
import { createFirestoreApi } from '../shared/firestore-api.mjs';
import { runFirestoreCheckIns } from '../shared/firestore-check-ins.mjs';
import { activeFirestoreStore } from '../shared/firestore-store.mjs';
import { postgresFactory } from '../shared/postgres.mjs';
import { prepareSchema } from '../scripts/sqlite.mjs';
import { exportPostgres, exportSqlite, importPostgres } from '../scripts/snapshot.mjs';
import { activateFirestore, exportFirestore, importFirestore } from '../scripts/firestore-migration.mjs';

const secret = 'test-gateway-secret';
const options = { gatewaySecret: secret, verifyPassword: async (password, hash) => password === 'test-password' && hash.startsWith('test-'),
  hashPassword: async () => 'test-registered-hash' };
const base = '/api/v1/check-in-timers';
const minutes = (count) => new Date(Date.now() + count * 60_000).toISOString();

function sqliteBackend(t) {
  const sqlite = new DatabaseSync(':memory:');
  t.after(() => sqlite.close());
  prepareSchema(sqlite, true);
  sqlite.exec("UPDATE users SET password_hash = 'test-admin-hash' WHERE username = 'admin'");
  const total = () => sqlite.prepare('SELECT total_changes() AS total').get().total;
  const run = ({ sql, args = [] }) => {
    const before = total();
    const rows = sqlite.prepare(sql).all(...args);
    return { rows, rowsAffected: total() - before };
  };
  const db = {
    execute: async (statement) => run(statement),
    batch: async (statements) => {
      sqlite.exec('BEGIN IMMEDIATE');
      try {
        const results = statements.map(run);
        sqlite.exec('COMMIT');
        return results;
      } catch (error) {
        sqlite.exec('ROLLBACK');
        throw error;
      }
    },
  };
  return sqlBackend(db, 'sqlite');
}

function sqlBackend(db, databaseType) {
  return {
    db, handler: createApi({ ...options, provider: 'supabase', databaseType, getDatabase: () => db }),
    run: () => runCheckIns(db),
    list: async (table) => (await db.execute({ sql: `SELECT * FROM ${table} ORDER BY id`, args: [] })).rows,
    set: (uuid, values) => db.execute({ sql: `UPDATE check_in_timers SET ${Object.keys(values).map((key) => `${key} = ?`).join(', ')}
      WHERE report_uuid = ?`, args: [...Object.values(values), uuid] }),
    silence: () => db.execute({ sql: 'UPDATE check_in_worker SET last_run_at = ?', args: [minutes(-10)] }),
  };
}

function seedSnapshot() {
  const directory = mkdtempSync(join(tmpdir(), 'agap-check-in-'));
  try {
    const file = join(directory, 'source.db');
    const sqlite = new DatabaseSync(file);
    prepareSchema(sqlite, true);
    sqlite.exec("UPDATE users SET password_hash = 'test-admin-hash' WHERE username = 'admin'");
    sqlite.close();
    return exportSqlite(file);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

async function postgresPool(t) {
  const pg = new PGlite();
  t.after(() => pg.close());
  await pg.exec('CREATE ROLE agap_api LOGIN');
  const migrations = new URL('../supabase/supabase/migrations/', import.meta.url);
  for (const name of readdirSync(migrations).filter((item) => item.endsWith('.sql')).sort()) {
    await pg.exec(readFileSync(new URL(name, migrations), 'utf8'));
  }
  const { rows } = await pg.query(`SELECT has_table_privilege('agap_api', 'agap.check_in_timers', 'UPDATE')
    AND has_sequence_privilege('agap_api', 'agap.check_in_timers_id_seq', 'USAGE') AS granted`);
  assert.equal(rows[0].granted, true);
  let queue = Promise.resolve();
  return { connect: async () => {
    const previous = queue;
    let release;
    queue = new Promise((resolve) => { release = resolve; });
    await previous;
    return { release, query: async (sql, values) => {
      const result = values?.length ? await pg.query(sql, values) : (await pg.exec(sql))[0];
      return { ...result, rowCount: result.affectedRows, command: sql.trim().split(/\s/)[0] };
    } };
  } };
}

async function firestoreBackend(t) {
  const database = new Firestore({ projectId: `demo-agap-timer-${Date.now()}` });
  t.after(() => database.terminate());
  const snapshot = seedSnapshot();
  await importFirestore(database, snapshot);
  await activateFirestore(database, snapshot);
  const db = await activeFirestoreStore(database);
  const update = (table, find, values) => db.transaction(async (tx) => tx.update(table, await find(tx), values));
  return {
    database, handler: createFirestoreApi({ ...options, getStore: () => activeFirestoreStore(database) }),
    run: () => runFirestoreCheckIns(db),
    list: (table) => db.list(table, { order: [['id', 'asc']] }),
    set: (uuid, values) => update('check_in_timers', (tx) => tx.find('check_in_timers', [['report_uuid', '==', uuid]]), values),
    silence: () => update('check_in_worker', (tx) => tx.get('check_in_worker', 'check-in-timers'), { last_run_at: minutes(-10) }),
  };
}

async function scenario(backend) {
  const call = async (path, { method = 'GET', body, token, expected = 200 } = {}) => {
    const response = await backend.handler(new Request(`https://api.example${path}`, { method, body: body && JSON.stringify(body),
      headers: { 'X-AGAP-Gateway': secret, ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}) } }));
    const data = response.status === 204 ? null : await response.json();
    assert.equal(response.status, expected, `${method} ${path} ${JSON.stringify(data)}`);
    return data;
  };
  const login = (username) => call('/api/v1/auth/login', { method: 'POST',
    body: { username, password: 'test-password', device_id: `device-${username}` } });
  const admin = (await login('admin')).token;
  const register = async (username) => {
    const { user } = await call('/api/v1/auth/register', { method: 'POST', expected: 201,
      body: { username, password: 'test-password', device_id: `device-${username}` } });
    await call(`/api/v1/admin/users/${user.id}/verify`, { method: 'PUT', token: admin });
    return { id: user.id, token: (await login(username)).token };
  };
  let count = 0;
  const arm = async (citizen, values = {}, expected = 201) => {
    const key = `${++count}`.padStart(12, 'a');
    return call(base, { method: 'POST', token: citizen.token, expected, body: { report_uuid: `timer-${key}`, transport_token: key,
      emergency_type: 'MEDICAL', due_at: minutes(60), ...values } });
  };
  const act = (citizen, timer, action, body, expected) => call(`${base}/${timer.report_uuid}/${action}`,
    { method: body ? 'PUT' : 'POST', token: citizen.token, body, expected });
  const latest = async (citizen) => (await call(base, { token: citizen.token })).timer;
  const expire = (timer) => backend.set(timer.report_uuid, { due_at: minutes(-6), raise_at: minutes(-1) });
  const incidents = async (timer) => (await backend.list('incidents')).filter((row) =>
    row.incident_uuid === timer.report_uuid || row.packet_hash === timer.transport_token);
  const reports = async (timer) => (await backend.list('incident_reports')).filter((row) => row.report_uuid === timer.report_uuid);
  const ana = await register('ana-citizen');
  const ben = await register('ben-citizen');

  // Nothing has run yet, so the phone must not rely on the server.
  const empty = await call(base, { token: ana.token });
  assert.deepEqual([empty.timer, empty.server_timer, empty.grace_seconds], [null, { running: false, last_run_at: null }, 300]);
  await call(base, { expected: 401 });
  await call(workerPath, { expected: 405 });
  await call(workerPath, { method: 'POST' });
  assert.equal((await call(base, { token: ana.token })).server_timer.running, true);
  await backend.silence();
  assert.equal((await call(base, { token: ana.token })).server_timer.running, false);

  // Limits.
  await arm({ token: admin }, {}, 403);
  for (const values of [{ due_at: minutes(-1) }, { due_at: minutes(25 * 60) }, { due_at: minutes(60).slice(0, 16) }, { due_at: undefined },
    { note: 'x'.repeat(501) }, { emergency_type: ' ' }, { latitude: 13 }, { latitude: 91, longitude: 1 }, { report_uuid: undefined }]) {
    await arm(ana, values, 400);
  }

  // Checked in on time. A retried request changes nothing.
  const position = { latitude: 13.1, longitude: 123.7, gps_accuracy_meters: 12, location_observed_at: minutes(-5) };
  const first = (await arm(ana, { note: 'Walking home', ...position })).timer;
  assert.deepEqual([first.status, first.note, first.latitude], ['ARMED', 'Walking home', 13.1]);
  assert.equal(Date.parse(first.raise_at) - Date.parse(first.due_at), 300_000);
  assert.equal((await call(base, { method: 'POST', token: ana.token, body: { ...first, note: 'Changed' } })).timer.note, 'Walking home');
  const second = await arm(ana, {}, 409);
  assert.deepEqual([second.code, second.timer.report_uuid], ['TIMER_ACTIVE', first.report_uuid]);
  assert.equal((await arm(ben, { report_uuid: first.report_uuid }, 409)).code, 'IDS_IN_USE');
  assert.equal((await arm(ben, { transport_token: first.transport_token }, 409)).timer, null);

  // Another citizen can neither see nor change it.
  assert.equal(await latest(ben), null);
  for (const action of ['check-in', 'cancel']) await act(ben, first, action, undefined, 404);
  await act(ben, first, 'extend', { due_at: minutes(90) }, 404);
  await act(ben, first, 'location', position, 404);

  // Positions only move forward in time, and 0,0 is never one.
  assert.equal((await act(ana, first, 'location', { ...position, latitude: 13.2, location_observed_at: minutes(-1) })).timer.latitude, 13.2);
  assert.equal((await act(ana, first, 'location', { ...position, latitude: 13.3, location_observed_at: minutes(-3) })).timer.latitude, 13.2);
  await act(ana, first, 'location', { latitude: 0, longitude: 0 }, 400);
  await backend.run();
  const done = (await act(ana, first, 'check-in')).timer;
  assert.deepEqual([done.status, done.note, done.latitude, done.location_observed_at], ['CHECKED_IN', '', null, null]);
  assert.equal((await act(ana, first, 'check-in')).timer.status, 'CHECKED_IN');
  assert.equal((await act(ana, first, 'extend', { due_at: minutes(90) }, 409)).code, 'TIMER_CLOSED');
  await expire(first);
  await backend.run();
  assert.equal((await incidents(first)).length, 0);

  // Extended: the old time passes without an SOS, and an earlier time is refused.
  const longer = (await arm(ana, { due_at: minutes(10) })).timer;
  await expire(longer);
  const extended = (await act(ana, longer, 'extend', { due_at: minutes(120) })).timer;
  assert.ok(extended.due_at > longer.due_at);
  await act(ana, longer, 'extend', { due_at: minutes(60) }, 400);
  await backend.run();
  assert.equal((await latest(ana)).status, 'ARMED');
  // Cancelled.
  assert.equal((await act(ana, longer, 'cancel')).timer.status, 'CANCELLED');
  await expire(longer);
  await backend.run();
  assert.equal((await incidents(longer)).length, 0);

  // Within the grace period nothing is sent, and a check-in still counts.
  const grace = (await arm(ana)).timer;
  await backend.set(grace.report_uuid, { due_at: minutes(-2), raise_at: minutes(3) });
  await backend.run();
  assert.equal((await act(ana, grace, 'check-in')).timer.status, 'CHECKED_IN');

  // Missed, with two workers at once: one incident, owned by the citizen.
  const missed = (await arm(ana, { emergency_type: 'CRIME', note: 'Jeepney from Daraga', ...position })).timer;
  await expire(missed);
  await Promise.all([backend.run(), backend.run()]);
  await backend.run();
  const [incident, ...extra] = await incidents(missed);
  assert.equal(extra.length, 0);
  assert.deepEqual([incident.citizen_id, incident.incident_type, incident.latitude, incident.location_observed_at],
    [ana.id, 'CRIME', 13.1, position.location_observed_at]);
  assert.match(incident.description, /^Missed check-in\..*Note: Jeepney from Daraga Last position recorded .*Philippine time/);
  const [report] = await reports(missed);
  assert.deepEqual([report.description, report.reporter_user_id, report.location_source], [incident.description, ana.id, 'GPS']);
  assert.equal((await call(`/api/v1/incidents/${incident.id}`, { token: ana.token })).id, incident.id);
  assert.match((await call(`/api/v1/incidents/${incident.id}`, { token: admin })).description, /^Missed check-in/);
  const raised = await latest(ana);
  assert.deepEqual([raised.status, raised.incident_id], ['RAISED', incident.id]);
  // Late check-in: the SOS stays open and the phone is told.
  for (const [action, body] of [['check-in'], ['cancel'], ['extend', { due_at: minutes(90) }]]) {
    const late = await act(ana, missed, action, body, 409);
    assert.deepEqual([late.code, late.timer.status, late.timer.incident_id], ['SOS_ALREADY_RAISED', 'RAISED', incident.id]);
  }
  assert.equal((await incidents(missed))[0].status, 'RECEIVED');
  // Server first, then the phone sends the same SOS, online and through a relay.
  const phoneReport = (timer, values = {}) => ({ report_uuid: timer.report_uuid, transport_token: timer.transport_token,
    emergency_type: timer.emergency_type, submission_type: 'QUICK_SOS', location_source: 'UNKNOWN', ...values });
  const relayed = (timer) => ({ packet_uuid: timer.transport_token, packet_hash: timer.transport_token,
    target_id: { raw: `BLE-BLE-BLE-BLE::${timer.transport_token}` }, incident_type: timer.emergency_type, channel: 'BLE_MESH',
    latitude: 13.5, longitude: 123.5, sender_device_id: 'device-ana-citizen' });
  const again = await call('/api/v1/incident-reports', { method: 'POST', token: ana.token, body: phoneReport(missed), expected: 201 });
  assert.equal(again.report.incident_id, incident.id);
  assert.equal((await call('/api/v1/telemetry/uplink', { method: 'POST', token: admin, body: relayed(missed) })).deduplicated, true);
  assert.equal((await incidents(missed)).length, 1);

  // Phone first, online. The unexplained SOS gains the missed check-in text.
  const online = (await arm(ana)).timer;
  const own = await call('/api/v1/incident-reports', { method: 'POST', token: ana.token, body: phoneReport(online), expected: 201 });
  await expire(online);
  await backend.run();
  assert.deepEqual((await incidents(online)).map((row) => row.id), [own.report.incident_id]);
  assert.match((await incidents(online))[0].description, /^Missed check-in/);
  assert.equal((await latest(ana)).incident_id, own.report.incident_id);

  // Phone first, through a relay, then a check-in before the server's turn.
  const mesh = (await arm(ana)).timer;
  await call('/api/v1/telemetry/uplink', { method: 'POST', token: admin, body: relayed(mesh) });
  const refused = await act(ana, mesh, 'check-in', undefined, 409);
  assert.deepEqual([refused.code, refused.timer.status], ['SOS_ALREADY_RAISED', 'RAISED']);
  const [viaMesh] = await incidents(mesh);
  assert.deepEqual([viaMesh.id, viaMesh.citizen_id, viaMesh.status], [refused.timer.incident_id, ana.id, 'RECEIVED']);
  await backend.run();
  assert.equal((await incidents(mesh)).length, 1);

  // Set offline, so the server never had it: only the phone's own report can say what the relayed SOS is.
  const offline = { report_uuid: 'offline-only-check-in', transport_token: 'offline-only-token', emergency_type: 'MEDICAL' };
  await call('/api/v1/telemetry/uplink', { method: 'POST', token: admin, body: relayed(offline) });
  const missedText = 'Missed check-in. The person did not check in by 2026-12-27 21:30 (Philippine time).';
  await call('/api/v1/incident-reports', { method: 'POST', token: ana.token, body: phoneReport(offline, { description: missedText }), expected: 201 });
  assert.deepEqual((await incidents(offline)).map((row) => row.description), [missedText]);

  // A type that an administrator added. The timer keeps its real code, and dispatchers see its name.
  const addType = (code, name, target_agency_type) => call('/api/v1/emergency-types', { method: 'POST', token: admin, expected: 201,
    body: { code, name, target_agency_type } });
  const listed = async (timer) => {
    const [{ id, incident_type }] = await incidents(timer);
    const history = await call(`/api/v1/incidents/${id}/status-history`, { token: admin });
    return [incident_type, ...history.map((row) => row.notes)];
  };
  await addType('Flood', 'Flood rescue', 'DRRMO');
  const flooded = (await arm(ana, { emergency_type: 'FLOOD' })).timer;
  assert.equal(flooded.emergency_type, 'Flood');
  await expire(flooded);
  await backend.run();
  assert.deepEqual(await listed(flooded), ['DISASTER', 'Reported type: Flood rescue (listed under Disaster).']);
  assert.equal((await reports(flooded))[0].emergency_type, 'Flood');

  // The phone's own SOS came first, through a relay that cannot name the type. The timer does.
  const floodedMesh = (await arm(ana, { emergency_type: 'Flood' })).timer;
  await call('/api/v1/telemetry/uplink', { method: 'POST', token: admin, body: { ...relayed(floodedMesh), incident_type: 'UNKNOWN' } });
  await expire(floodedMesh);
  await backend.run();
  const [type, unnamed, ...names] = await listed(floodedMesh);
  assert.deepEqual([type, names], ['DISASTER', ['Reported type: Flood rescue (listed under Disaster).']]);
  assert.match(unnamed, /type of emergency is not known/);

  // The type is deleted while the timer runs, or before a phone that still has it sets one: the SOS is sent, under its code.
  const { id: goneId } = await addType('LANDSLIDE', 'Landslide', 'DRRMO');
  const gone = (await arm(ana, { emergency_type: 'LANDSLIDE' })).timer;
  await call(`/api/v1/emergency-types/${goneId}`, { method: 'DELETE', token: admin, expected: 204 });
  await expire(gone);
  await backend.run();
  const late = (await arm(ana, { emergency_type: 'LANDSLIDE' })).timer;
  await expire(late);
  await backend.run();
  assert.equal((await latest(ana)).status, 'RAISED');
  for (const timer of [gone, late]) {
    assert.deepEqual(await listed(timer), ['ACCIDENT', 'Reported type: LANDSLIDE (listed under Accident).']);
  }

  // No position: 0,0 is stored as none, and the report says so.
  const nowhere = (await arm(ana, { latitude: 0, longitude: 0 })).timer;
  assert.equal(nowhere.latitude, null);
  await expire(nowhere);
  // A worker stopped after claiming it. The next run finishes the job.
  await backend.set(nowhere.report_uuid, { status: 'RAISING' });
  await backend.run();
  const [unlocated] = await reports(nowhere);
  assert.deepEqual([unlocated.latitude, unlocated.longitude, unlocated.location_source], [null, null, 'UNKNOWN']);
  assert.match(unlocated.description, /No position was available/);

  // A check-in racing the worker either stops the SOS or is told it was sent. Never both.
  for (let round = 0; round < 5; round++) {
    const race = (await arm(ana)).timer;
    await expire(race);
    const [answer] = await Promise.all([
      backend.handler(new Request(`https://api.example${base}/${race.report_uuid}/check-in`, { method: 'POST',
        headers: { 'X-AGAP-Gateway': secret, Authorization: `Bearer ${ana.token}` } })), backend.run(),
    ]);
    await backend.run();
    assert.equal((await incidents(race)).length, answer.status === 409 ? 1 : 0);
    assert.equal((await latest(ana)).status, answer.status === 409 ? 'RAISED' : 'CHECKED_IN');
  }

  // Somebody else already holds the IDs: the alert still goes out, once.
  const taken = (await arm(ana)).timer;
  await call('/api/v1/incident-reports', { method: 'POST', token: ben.token, body: phoneReport(taken), expected: 201 });
  await expire(taken);
  await backend.run();
  await backend.run();
  assert.equal((await latest(ana)).status, 'RAISED');
  assert.equal((await backend.list('incidents')).filter((row) => row.incident_uuid === `${taken.report_uuid}-check-in` && row.citizen_id === ana.id).length, 1);

  // Suspended after arming: the SOS is still sent. Deleting the account waits for the timer.
  const suspended = (await arm(ben)).timer;
  await call(`/api/v1/admin/users/${ben.id}/status`, { method: 'PUT', token: admin, body: { status: 'SUSPENDED' } });
  await call(`/api/v1/admin/users/${ben.id}`, { method: 'DELETE', token: admin, expected: 409 });
  await expire(suspended);
  await backend.run();
  const [flagged] = await incidents(suspended);
  assert.equal(flagged.citizen_id, ben.id);
  assert.match(flagged.description, /no longer approved/);
  await call(`/api/v1/admin/users/${ben.id}`, { method: 'DELETE', token: admin, expected: 204 });
  assert.equal((await incidents(suspended)).length, 1);
}

test('check-in timers on SQLite', async (t) => scenario(sqliteBackend(t)));

test('check-in timers on PostgreSQL, and in a snapshot', async (t) => {
  const pool = await postgresPool(t);
  await importPostgres(pool, seedSnapshot());
  await scenario(sqlBackend(postgresFactory(() => pool, 'local-postgres')(), 'postgres'));
  const snapshot = await exportPostgres(pool);
  assert.ok(snapshot.tables.check_in_timers.length > 0);
  assert.equal(snapshot.tables.check_in_worker, undefined);
  await importPostgres(pool, snapshot, { replace: true });
  assert.equal((await exportPostgres(pool)).digest, snapshot.digest);
});

test('check-in timers on Firestore', { skip: !process.env.FIRESTORE_EMULATOR_HOST }, async (t) => {
  const backend = await firestoreBackend(t);
  await scenario(backend);
  assert.ok((await exportFirestore(backend.database)).tables.check_in_timers.length > 0);
});

test('the timer worker endpoint fails closed', async (t) => {
  const { db } = sqliteBackend(t);
  const post = (gatewaySecret, headers = {}) => createApi({ ...options, gatewaySecret, provider: 'test', getDatabase: () => db })(
    new Request(`https://api.example${workerPath}`, { method: 'POST', headers }));
  assert.equal((await post('', { 'X-AGAP-Gateway': '' })).status, 404);
  assert.equal((await post(null, { 'X-AGAP-Gateway': secret })).status, 404);
  assert.equal((await post(secret)).status, 404);
  assert.equal((await post(secret, { 'X-AGAP-Gateway': 'test-gateway-secreT' })).status, 404);
  assert.equal((await post(secret, { 'X-AGAP-Gateway': secret })).status, 200);
});

test('the gateway schedule reaches only the active backend, and clients cannot reach the worker', async () => {
  const calls = [];
  const upstream = async (url, init) => {
    calls.push([url.href, init.method, init.headers['X-AGAP-Gateway']]);
    return Response.json({}, { status: calls.length > 1 ? 503 : 200 });
  };
  const env = { AGAP_BACKEND: 'supabase', AGAP_GATEWAY_SECRET: secret, AGAP_ALLOWED_ORIGINS: '',
    AGAP_SUPABASE_ORIGIN: 'https://postgres.example/functions/v1/agap-postgres', AGAP_FIRESTORE_ORIGIN: 'https://firestore.example/api' };
  await sendWorkerRun(env, upstream);
  assert.deepEqual(calls, [[`https://postgres.example/functions/v1/agap-postgres${workerPath}`, 'POST', secret]]);
  await assert.rejects(sendWorkerRun({ ...env, AGAP_BACKEND: 'firestore' }, upstream), /503/);
  assert.equal(calls[1][0], `https://firestore.example/api${workerPath}`);
  await sendWorkerRun({ ...env, AGAP_BACKEND: 'maintenance' }, upstream);
  await assert.rejects(sendWorkerRun({ ...env, AGAP_GATEWAY_SECRET: '' }, upstream), /missing/);
  const gateway = createGateway(upstream);
  for (const path of [workerPath, `/api/v1/..${workerPath}`, `/api/v1/%2e%2e/%2e%2e${workerPath}`]) {
    assert.equal((await gateway(new Request(`https://api.example${path}`, { method: 'POST' }), env)).status, 404);
  }
  assert.equal(calls.length, 2);
});
