import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { test } from 'node:test';
import { prepareSchema } from '../scripts/sqlite.mjs';
import { createApi } from '../shared/api.mjs';

function fixture(t, provider = 'cloudflare', mounts = []) {
  const sqlite = new DatabaseSync(':memory:');
  t.after(() => sqlite.close());
  prepareSchema(sqlite, true);
  sqlite.exec(`UPDATE users SET password_hash = 'test-admin-hash' WHERE username = 'admin';
    INSERT INTO users (username, password_hash, role, account_status, is_verified)
      VALUES ('test-responder', 'test-responder-hash', 'RESPONDER', 'APPROVED', 1)`);
  function run({ sql, args = [] }) {
    const statement = sqlite.prepare(sql);
    const before = sqlite.prepare('SELECT total_changes() AS total').get().total;
    const rows = statement.all(...args);
    const after = sqlite.prepare('SELECT total_changes() AS total').get().total;
    return { rows, rowsAffected: after - before };
  }
  const db = {
    execute: async (statement) => run(statement),
    batch: async (statements, mode) => {
      sqlite.exec(mode === 'write' ? 'BEGIN IMMEDIATE' : 'BEGIN');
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
  const handler = createApi({
    provider, mounts, getDatabase: () => db, origins: 'https://agap.example',
    verifyPassword: async (password, hash) => password === 'a-test-password' && hash.startsWith('test-'),
    hashPassword: async () => 'test-registered-hash',
  });
  const call = (path, { method = 'GET', body, token, origin = 'https://agap.example' } = {}) =>
    handler(new Request(`https://api.example${path}`, {
      method,
      headers: {
        Origin: origin,
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...(body ? { 'Content-Type': 'application/json' } : {}),
      },
      body: body ? JSON.stringify(body) : undefined,
    }));
  return { sqlite, call };
}

async function expectJson(response, status) {
  const data = await response.json();
  assert.equal(response.status, status, JSON.stringify(data));
  return data;
}

const credentials = { username: 'admin', password: 'a-test-password' };
const endpoint = '/api/v1';

for (const [provider, prefix, mounts] of [
  ['cloudflare', '', []],
  ['supabase', '/functions/v1/agap-api', ['/functions/v1/agap-api', '/agap-api']],
  ['firebase', '/agapApi', ['/agapApi']],
]) {
  test(`${provider} health, CORS, sign-in and session rotation`, async (t) => {
    const { call, sqlite } = fixture(t, provider, mounts);
    const health = await expectJson(await call(`${prefix}/health`), 200);
    assert.equal(health.provider, provider);
    const base = `${prefix}${endpoint}`;
    const preflight = await call(`${base}/users/me`, { method: 'OPTIONS' });
    assert.equal(preflight.status, 204);
    assert.equal(preflight.headers.get('access-control-allow-origin'), 'https://agap.example');
    assert.equal((await call(`${base}/users/me`, { origin: 'https://other.example' })).status, 403);
    assert.equal((await call(`${base}/users/me`)).status, 401);
    const responder = await expectJson(await call(`${base}/auth/login`, {
      method: 'POST', body: { ...credentials, username: 'test-responder' },
    }), 200);
    assert.equal((await call(`${base}/users`, { token: responder.token })).status, 403);
    const session = await expectJson(await call(`${base}/auth/login`, { method: 'POST', body: credentials }), 200);
    assert.equal(session.user.role, 'ADMIN');
    assert.equal(session.user.is_verified, true);
    assert.equal('password_hash' in session.user, false);
    assert.equal(sqlite.prepare('SELECT access_hash FROM hosted_sessions').get().access_hash === session.token, false);
    const profile = await expectJson(await call(`${base}/users/me`, { token: session.token }), 200);
    assert.equal(profile.id, session.user.id);
    const refresh = () => call(`${base}/auth/refresh`, { method: 'POST', body: { refresh_token: session.refresh_token } });
    const refreshed = await expectJson(await refresh(), 200);
    assert.equal((await refresh()).status, 401);
    assert.equal((await call(`${base}/users/me`, { token: session.token })).status, 401);
    assert.equal((await call(`${base}/auth/logout`, {
      method: 'POST', token: refreshed.token, body: { refresh_token: refreshed.refresh_token },
    })).status, 204);
    assert.equal((await call(`${base}/users/me`, { token: refreshed.token })).status, 401);
  });
}

test('web console registries, incident intake, dispatch and chat share durable records', async (t) => {
  const { call, sqlite } = fixture(t);
  const { token } = await expectJson(await call(`${endpoint}/auth/login`, { method: 'POST', body: credentials }), 200);
  const api = (path, method = 'GET', body) => call(`${endpoint}${path}`, { token, method, body });
  assert.deepEqual(sqlite.prepare('SELECT DISTINCT status FROM rescue_units').all().map((row) => row.status), ['IDLE'], 'a new database starts with units that can be sent');
  const agency = await expectJson(await api('/agencies', 'POST', {
    code: 'QA-EMS', name: 'Test EMS', type: 'MEDICAL', region_code: '05', province_code: '05',
    muni_code: '12', barangay_code: '01', is_active: true,
  }), 201);
  const target = '05-05-12-01::01d7da90-0f95-4653-9a16-419803290fec';
  const unit = await expectJson(await api('/responders', 'POST', {
    agency_id: agency.id, unit_callsign: 'QA-UNIT', target_id: target,
  }), 201);
  const [responder] = await expectJson(await api('/users?role=RESPONDER'), 200);
  const member = await expectJson(await api(`/rescue-units/${unit.id}/members`, 'POST',
    { responder_id: responder.id, is_leader: true }), 201);
  assert.equal(member.is_leader, true);
  const intake = {
    incident_uuid: '01d7da90-0f95-4653-9a16-419803290fec', target_id: { raw: target },
    incident_type: 'MEDICAL', latitude: 13.14, longitude: 123.74, sender_device_id: 'integration',
  };
  const record = await expectJson(await api('/incidents', 'POST', intake), 201);
  const duplicate = await expectJson(await api('/incidents', 'POST', intake), 200);
  assert.equal(duplicate.id, record.id);
  assert.equal(record.target_id.region, '05');
  const notifications = await expectJson(await api('/notifications'), 200);
  assert.equal(notifications.length, 1);
  assert.equal((await api(`/notifications/${notifications[0].id}/read`, 'PUT')).status, 204);
  assert.equal((await expectJson(await api('/notifications?unread=true'), 200)).length, 0);
  const page = await expectJson(await api('/incidents?exclude_demo=true&limit=10&offset=0'), 200);
  assert.equal(page.total, 1);
  assert.equal(page.incidents[0].status, 'RECEIVED');
  const path = `/incidents/${record.id}`;
  await expectJson(await api(`${path}/status`, 'PUT', { status: 'ACKNOWLEDGED' }), 200);
  const assignment = await expectJson(await api(`${path}/dispatch`, 'POST', { unit_id: unit.id }), 201);
  assert.equal(assignment.unit_callsign, 'QA-UNIT');
  assert.deepEqual(sqlite.prepare("SELECT user_id, incident_id, payload FROM notifications WHERE type = 'DISPATCH_ASSIGNMENT'").all()
    .map((row) => ({ ...row })), [{ user_id: responder.id, incident_id: record.id,
    payload: `Your unit QA-UNIT has been dispatched to incident #${record.id}` }]);
  assert.equal((await api(`${path}/dispatch`, 'POST', { unit_id: unit.id })).status, 409);
  assert.equal((await api(`/responders/${unit.id}`, 'DELETE')).status, 409);
  const dispatchStatus = `${path}/dispatches/${assignment.id}/status`;
  for (const status of ['ACCEPTED', 'EN_ROUTE', 'ON_SCENE', 'COMPLETED']) {
    await expectJson(await api(dispatchStatus, 'PUT', { status }), 200);
  }
  const history = await expectJson(await api(`/incidents/status-history?incident_ids=${record.id}`), 200);
  assert.deepEqual(history[record.id].map((row) => row.status),
    ['RECEIVED', 'ACKNOWLEDGED', 'DISPATCHED', 'EN_ROUTE', 'ON_SCENE', 'RESOLVED']);
  const message = { custom_message: 'Test message', client_message_id: 'message-1' };
  const sent = await expectJson(await api(`${path}/messages`, 'POST', message), 201);
  const replay = await expectJson(await api(`${path}/messages`, 'POST', message), 200);
  assert.equal(sent.id, replay.id);
  assert.equal((await expectJson(await api(`${path}/messages`), 200)).length, 1);
  assert.equal((await expectJson(await api(`/responders/${unit.id}`), 200)).status, 'IDLE');
  const report = await expectJson(await api('/reports/operations'), 200);
  assert.deepEqual([report.total_incidents, report.resolved_incidents, report.active_incidents], [1, 1, 0]);
  assert.deepEqual(report.unit_deployments, [{ label: 'QA-UNIT', count: 1 }]);
  assert.deepEqual(report.agency_dispatches, [{ label: 'Test EMS', count: 1 }]);
  assert.deepEqual(report.barangay_distribution, [{ label: '12 / 01', count: 1 }]);
  for (const field of ['average_ack_minutes', 'average_dispatch_minutes', 'average_arrival_minutes', 'average_response_minutes']) {
    assert.equal(typeof report[field], 'number', field);
  }
  assert.ok((await expectJson(await api('/admin/audit-logs'), 200)).length > 0);
  assert.deepEqual(sqlite.prepare('PRAGMA foreign_key_check').all(), []);
});

test('Android reports, BLE retries and incremental sync respect account ownership', async (t) => {
  const { call, sqlite } = fixture(t);
  const login = async (username, expected = 200) => expectJson(await call(`${endpoint}/auth/login`, {
    method: 'POST', body: { ...credentials, username, device_id: `device-${username}` },
  }), expected);
  const api = (token, path, method = 'GET', body) => call(`${endpoint}${path}`, { token, method, body });
  const admin = await login('admin');
  const responder = await login('test-responder');
  const citizenRegistration = async (username) => {
    const registered = await expectJson(await api(null, '/auth/register', 'POST', {
      ...credentials, username, role: 'CITIZEN', device_id: `device-${username}`,
    }), 201);
    assert.equal(registered.user.account_status, 'PENDING');
    assert.match((await login(username, 403)).error, /pending/);
    await expectJson(await api(admin.token, `/admin/users/${registered.user.id}/verify`, 'PUT'), 200);
    return login(username);
  };
  assert.equal((await api(null, '/auth/register', 'POST', { ...credentials, role: 'ADMIN' })).status, 403);
  const citizen = await citizenRegistration('citizen-a');
  const other = await citizenRegistration('citizen-b');
  const packet = {
    incident_uuid: '001122334455', packet_uuid: '001122334455', packet_hash: '001122334455',
    target_id: { raw: 'BLE-BLE-BLE-BLE::001122334455' }, incident_type: 'MEDICAL', channel: 'BLE_MESH',
    latitude: 13.14, longitude: 123.74, sender_device_id: 'device-citizen-a', hop_count: 2,
    timestamp: '2026-11-04T05:30:00Z',
  };
  const events = [{ packet_hash: packet.packet_hash, packet_type: 'SOS', event_type: 'RELAYED', recorded_at: packet.timestamp }];
  assert.equal((await expectJson(await api(responder.token, '/mesh/events/batch', 'POST', { events }), 200)).recorded, 1);
  assert.equal((await expectJson(await api(responder.token, '/mesh/events/batch', 'POST', { events }), 200)).recorded, 0);
  // A phone's history also holds types the database does not store. They must not hold up the others.
  const history = ['STATUS:6', 'ACK', 'ANNOUNCEMENT', 'INCIDENT_REPORT', 'STATUS', 'SOS'].map((packet_type) => (
    { packet_hash: packet.packet_hash, packet_type, event_type: 'RECEIVED', recorded_at: packet.timestamp }));
  assert.equal((await expectJson(await api(responder.token, '/mesh/events/batch', 'POST', { events: history }), 200)).recorded, 3);
  assert.deepEqual(sqlite.prepare(`SELECT p.packet_type FROM mesh_delivery_events e JOIN mesh_packets p ON p.id = e.packet_id
    WHERE e.event_type = 'RECEIVED' ORDER BY e.id`).all().map((row) => row.packet_type), ['ACK', 'STATUS', 'SOS']);
  // The same goes for an event with a value that cannot be right.
  const good = { ...events[0], event_type: 'UPLINKED' };
  const damaged = [{ latitude: 200 }, { longitude: -200 }, { latitude: '13' }, { recorded_at: 'yesterday' },
    { packet_hash: 'not an ID' }, { packet_hash: undefined }].map((values) => ({ ...good, ...values }));
  assert.equal((await expectJson(await api(responder.token, '/mesh/events/batch', 'POST',
    { events: [good, ...damaged, null, { ...good, event_type: 'TARGET_REACHED' }] }), 200)).recorded, 2);
  for (const batch of [undefined, 'none', Array(201).fill(good)]) {
    assert.equal((await api(responder.token, '/mesh/events/batch', 'POST', { events: batch })).status, 400);
  }
  const upload = () => api(responder.token, '/telemetry/uplink', 'POST', packet);
  assert.equal((await expectJson(await upload(), 200)).deduplicated, false);
  assert.equal((await expectJson(await upload(), 200)).deduplicated, true);
  const report = {
    report_uuid: 'f081bdcc-fd9d-4dea-bbf8-7961096003ae', transport_token: packet.packet_hash,
    emergency_type: 'MEDICAL', origin_channel: 'BLE_MESH', latitude: packet.latitude, longitude: packet.longitude,
    description: 'Citizen report after a BLE relay',
  };
  const firstReport = await expectJson(await api(citizen.token, '/incident-reports', 'POST', report), 201);
  const again = await expectJson(await api(citizen.token, '/incident-reports', 'POST', report), 201);
  const incidentId = firstReport.report.incident_id;
  assert.equal(again.report.incident_id, incidentId);
  assert.equal((await api(other.token, '/incident-reports', 'POST', report)).status, 403);
  assert.equal((await api(other.token, `/incidents/${incidentId}`)).status, 404);
  assert.equal((await api(citizen.token, `/incidents/${incidentId}/status`, 'PUT', { status: 'CANCELLED' })).status, 403);
  assert.equal((await api(responder.token, `/incidents/${incidentId}/status`, 'PUT', { status: 'ACKNOWLEDGED' })).status, 403);
  assert.equal((await api(responder.token, `/incidents/${incidentId}/messages`)).status, 403);
  assert.equal((await expectJson(await api(admin.token, '/incidents'), 200)).incidents[0].id, incidentId);
  assert.deepEqual((await expectJson(await api(other.token, '/sync/bootstrap'), 200)).active_incidents, []);
  const changes = await expectJson(await api(citizen.token, '/sync/changes'), 200);
  assert.equal(changes.incidents[0].id, incidentId);
  assert.equal(changes.incidents[0].hop_count, 2);
  const cursor = encodeURIComponent(changes.server_time);
  assert.deepEqual((await expectJson(await api(citizen.token, `/sync/changes?since=${cursor}`), 200)).incidents, []);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS count FROM incidents').get().count, 1);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS count FROM notifications WHERE type = ?').get('NEW_INCIDENT').count, 1);
  assert.equal(sqlite.prepare('SELECT incident_id FROM mesh_packets WHERE packet_uuid = ?').get(packet.packet_uuid).incident_id, incidentId);
});

test('a relayed SOS is kept when one of its values cannot be right', async (t) => {
  const { call } = fixture(t);
  const { token } = await expectJson(await call(`${endpoint}/auth/login`, { method: 'POST', body: credentials }), 200);
  const upload = (id, values) => call(`${endpoint}/telemetry/uplink`, { method: 'POST', token, body: {
    packet_uuid: id, packet_hash: id, target_id: { raw: `BLE-BLE-BLE-BLE::${id}` }, incident_type: 'MEDICAL', channel: 'BLE_MESH',
    latitude: 13.14, longitude: 123.74, gps_accuracy: 5, sender_device_id: 'device-a', ...values,
  } });
  const relay = async (id, values) => (await expectJson(await upload(id, values), 200)).incident;
  const position = async (...packet) => {
    const { latitude, longitude, gps_accuracy } = await relay(...packet);
    return [latitude, longitude, gps_accuracy];
  };

  assert.deepEqual(await position('too-far-north', { latitude: 200 }), [0, 0, 0]);
  assert.deepEqual(await position('too-far-west', { longitude: -200 }), [0, 0, 0]);
  assert.deepEqual(await position('no-position', { latitude: 0, longitude: 0, gps_accuracy: 0 }), [0, 0, 0]);
  assert.deepEqual(await position('on-the-edge', { latitude: -90, longitude: 180 }), [-90, 180, 5]);
  // PostgreSQL cannot store a NUL character. Without a device, the SOS is anonymous.
  assert.equal((await relay('bad-device', { sender_device_id: 'DEV\u0000X' })).sender_device_id, '');

  const unknown = await relay('new-type', { incident_type: 'UNKNOWN' });
  assert.equal(unknown.incident_type, 'ACCIDENT');
  const [received] = await expectJson(await call(`${endpoint}/incidents/${unknown.id}/status-history`, { token }), 200);
  assert.match(received.notes, /type of emergency is not known/);
  const notifications = await expectJson(await call(`${endpoint}/notifications`, { token }), 200);
  assert.match(notifications.find((item) => item.incident_id === unknown.id).payload, /^New incident received\. The type of emergency is not known/);
  assert.equal(notifications.filter((item) => item.payload === 'New medical incident received').length, 5);

  // The retired type is not an SOS of its own, and a phone that is online can correct its values.
  for (const values of [{ incident_type: 'LOCATION_UPDATE' }, { channel: 'ONLINE', latitude: 200 }, { channel: 'ONLINE', incident_type: 'UNKNOWN' }]) {
    assert.equal((await upload('refused', values)).status, 400, JSON.stringify(values));
  }
});

test('an SOS of an added type is listed under the type of its agency, and names the real one', async (t) => {
  const { call } = fixture(t);
  const api = async (token, path, method = 'GET', body, status = 200) => {
    const response = await call(`${endpoint}${path}`, { token, method, body });
    return status === 204 ? assert.equal(response.status, 204) : expectJson(response, status);
  };
  const login = async (username) => (await api(null, '/auth/login', 'POST', { ...credentials, username, device_id: `device-${username}` })).token;
  const admin = await login('admin');
  const { user } = await api(null, '/auth/register', 'POST', { ...credentials, username: 'citizen-a', device_id: 'device-citizen-a' }, 201);
  await api(admin, `/admin/users/${user.id}/verify`, 'PUT');
  const citizen = await login('citizen-a');
  const add = (code, name, target_agency_type, values = {}) =>
    api(admin, '/emergency-types', 'POST', { code, name, target_agency_type, ...values }, 201);
  let count = 0;
  const send = (emergency_type, status = 201, key = `added-${++count}`) =>
    api(citizen, '/incident-reports', 'POST', { report_uuid: `report-${key}`, transport_token: key, emergency_type }, status);
  const seen = async (id) => {
    const [incident, history, notifications] = await Promise.all([api(admin, `/incidents/${id}`),
      api(admin, `/incidents/${id}/status-history`), api(admin, '/notifications')]);
    return { type: incident.incident_type, history: history.map((row) => [row.status, row.notes]),
      notifications: notifications.filter((item) => item.incident_id === id).map((item) => [item.type, item.payload]).sort() };
  };

  for (const [agency, type, label] of [['POLICE', 'CRIME', 'Crime'], ['FIRE', 'FIRE', 'Fire'], ['MEDICAL', 'MEDICAL', 'Medical'],
    ['DRRMO', 'DISASTER', 'Disaster'], ['RESCUE', 'ACCIDENT', 'Accident'], ['VOLUNTEER', 'ACCIDENT', 'Accident'], [null, 'ACCIDENT', 'Accident']]) {
    // The web console stores the code as it was typed. The SOS button sends it in capitals.
    const code = `Added-${agency}`;
    await add(code, `Type of ${agency}`, agency);
    const { report } = await send(code.toUpperCase());
    const note = `Reported type: Type of ${agency} (listed under ${label}).`;
    assert.equal(report.emergency_type, code);
    assert.deepEqual(await seen(report.incident_id), { type, history: [['RECEIVED', note]],
      notifications: [['NEW_INCIDENT', `New incident received. ${note}`]] });
  }

  // The standard types stay as they are.
  const { report: standard } = await send('medical');
  assert.equal(standard.emergency_type, 'MEDICAL');
  assert.deepEqual(await seen(standard.incident_id), { type: 'MEDICAL', history: [['RECEIVED', null]],
    notifications: [['NEW_INCIDENT', 'New medical incident received']] });

  // Phones keep a type that was switched off. Once it is deleted, only the code they send is left.
  const retired = await add('retired', 'Retired', 'FIRE', { is_active: false });
  assert.equal((await send('RETIRED')).report.emergency_type, 'retired');
  await api(admin, `/emergency-types/${retired.id}`, 'DELETE', undefined, 204);
  const { report: deleted } = await send('RETIRED');
  const codeOnly = 'Reported type: RETIRED (listed under Accident).';
  assert.equal(deleted.emergency_type, 'RETIRED');
  assert.deepEqual(await seen(deleted.incident_id), { type: 'ACCIDENT', history: [['RECEIVED', codeOnly]],
    notifications: [['NEW_INCIDENT', `New incident received. ${codeOnly}`]] });
  for (const type of [' ', 7, null]) {
    assert.equal((await send(type, 400)).error, 'Invalid emergency_type', String(type));
  }

  // Codes that differ only in letter case are different types to the database.
  await add('flood', 'Flooded road', 'POLICE');
  await add('FLOOD', 'Flood rescue', 'DRRMO');
  assert.deepEqual([(await send('flood')).report.emergency_type, (await send('FLOOD')).report.emergency_type], ['flood', 'FLOOD']);

  // A relayed SOS cannot name the type. The sender's own report does, once.
  const relay = async (key, incident_type) => (await api(admin, '/telemetry/uplink', 'POST', { packet_uuid: key, packet_hash: key,
    target_id: { raw: `BLE-BLE-BLE-BLE::${key}` }, incident_type, channel: 'BLE_MESH', latitude: 13.14, longitude: 123.74,
    sender_device_id: 'device-citizen-a' })).incident.id;
  const relayed = await relay('relayed-first', 'UNKNOWN');
  await api(admin, `/incidents/${relayed}/status`, 'PUT', { status: 'ACKNOWLEDGED' });
  const before = await seen(relayed);
  assert.equal(before.type, 'ACCIDENT');
  assert.match(before.history[0][1], /type of emergency is not known/);
  const { server_time: cursor } = await api(admin, '/sync/changes');
  assert.equal((await send('FLOOD', 201, 'relayed-first')).report.incident_id, relayed);
  const named = { type: 'DISASTER', history: [...before.history, ['ACKNOWLEDGED', 'Reported type: Flood rescue (listed under Disaster).']],
    notifications: [['INCIDENT_TYPE_UPDATED', 'Reported type: Flood rescue (listed under Disaster).'], ...before.notifications] };
  assert.deepEqual(await seen(relayed), named);
  const { incidents: [changed] } = await api(admin, `/sync/changes?since=${encodeURIComponent(cursor)}`);
  assert.deepEqual([changed.id, changed.incident_type], [relayed, 'DISASTER']);
  await send('FLOOD', 201, 'relayed-first');
  await relay('relayed-first', 'UNKNOWN');
  assert.deepEqual(await seen(relayed), named);

  // So does a report of a deleted type, with its code.
  const relayedDeleted = await relay('relayed-deleted', 'UNKNOWN');
  assert.equal((await send('RETIRED', 201, 'relayed-deleted')).report.incident_id, relayedDeleted);
  const coded = await seen(relayedDeleted);
  assert.deepEqual([coded.type, coded.history.at(-1), coded.notifications[0]],
    ['ACCIDENT', ['RECEIVED', codeOnly], ['INCIDENT_TYPE_UPDATED', codeOnly]]);

  // A type that the relayed SOS did name stays.
  const known = await relay('relayed-known', 'FIRE');
  const asFire = await seen(known);
  await send('FLOOD', 201, 'relayed-known');
  assert.deepEqual(await seen(known), asFire);
});
