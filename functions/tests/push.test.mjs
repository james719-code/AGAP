import assert from 'node:assert/strict';
import { generateKeyPairSync, verify } from 'node:crypto';
import { readFileSync, readdirSync } from 'node:fs';
import { test } from 'node:test';
import { PGlite } from '@electric-sql/pglite';
import { Firestore } from '@google-cloud/firestore';
import { createApi } from '../shared/api.mjs';
import { createFirestoreApi } from '../shared/firestore-api.mjs';
import { createFirestoreStore } from '../shared/firestore-store.mjs';
import { postgresFactory } from '../shared/postgres.mjs';
import { createPush } from '../shared/push.mjs';

const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048,
  publicKeyEncoding: { type: 'spki', format: 'pem' }, privateKeyEncoding: { type: 'pkcs8', format: 'pem' } });
const email = 'push@demo-agap.iam.gserviceaccount.com';
const serviceAccount = JSON.stringify({ type: 'service_account', project_id: 'demo-agap', client_email: email, private_key: privateKey }, null, 2);
const options = { gatewaySecret: 'test-gateway-secret', hashPassword: async () => 'test-registered-hash',
  verifyPassword: async (password, hash) => password === 'test-password' && hash.startsWith('test-') };
const past = new Date(Date.now() - 60_000).toISOString();
const administrator = { username: 'admin', password_hash: 'test-admin-hash', role: 'ADMIN', account_status: 'APPROVED', is_verified: 1 };

/** Stands in for Google. Each send gets the next of `answers`, and succeeds once they are used up. */
function fakeGoogle() {
  const google = { sent: [], assertions: [], answers: [] };
  google.fetch = async (url, { method, headers, body }) => {
    assert.equal(method, 'POST');
    if (url === 'https://oauth2.googleapis.com/token') {
      assert.equal(body.get('grant_type'), 'urn:ietf:params:oauth:grant-type:jwt-bearer');
      google.assertions.push(body.get('assertion'));
      return Response.json({ access_token: `token-${google.assertions.length}`, expires_in: 3599 });
    }
    assert.equal(url, 'https://fcm.googleapis.com/v1/projects/demo-agap/messages:send');
    google.sent.push({ ...JSON.parse(body).message, authorization: headers.Authorization });
    const answer = google.answers.shift() ?? 200;
    if (answer instanceof Error) throw answer;
    return Response.json(answer === 200 ? { name: 'projects/demo-agap/messages/1' } : { error: { message: 'Refused' } }, { status: answer });
  };
  return google;
}

const pushTo = (google, values) => createPush(serviceAccount, { fetch: google.fetch, retryAfterMs: [0, 0], ...values });

async function postgresBackend(t, push) {
  const pg = new PGlite();
  t.after(() => pg.close());
  await pg.exec('CREATE ROLE agap_api LOGIN');
  const migrations = new URL('../supabase/supabase/migrations/', import.meta.url);
  for (const name of readdirSync(migrations).sort()) await pg.exec(readFileSync(new URL(name, migrations), 'utf8'));
  await pg.query('INSERT INTO agap.users (username, password_hash, role, account_status, is_verified) VALUES ($1, $2, $3, $4, $5)',
    Object.values(administrator));
  // The API has only the rights of this role.
  await pg.exec('SET ROLE agap_api');
  let free = Promise.resolve();
  const pool = { connect: async () => {
    const previous = free;
    let release;
    free = new Promise((resolve) => { release = resolve; });
    await previous;
    return { release, query: async (sql, values) => {
      const result = values?.length ? await pg.query(sql, values) : (await pg.exec(sql))[0];
      return { ...result, rowCount: result.affectedRows, command: sql.trim().split(/\s/)[0] };
    } };
  } };
  const getDatabase = postgresFactory(() => pool, 'local-postgres');
  return {
    handler: createApi({ ...options, provider: 'supabase', databaseType: 'postgres', getDatabase, push }),
    expireSessions: (user) => getDatabase().execute({ sql: 'UPDATE hosted_sessions SET refresh_expires_at = ? WHERE user_id = ?', args: [past, user] }),
  };
}

async function firestoreBackend(t, push) {
  const database = new Firestore({ projectId: `demo-agap-push-${Date.now()}` });
  t.after(() => database.terminate());
  const db = createFirestoreStore(database);
  await db.transaction((tx) => tx.insert('users', administrator));
  return {
    handler: createFirestoreApi({ ...options, getStore: () => db, push }),
    expireSessions: (user) => db.transaction(async (tx) => {
      for (const session of await tx.list('hosted_sessions', { where: [['user_id', '==', user]] })) {
        await tx.update('hosted_sessions', session, { refresh_expires_at: past });
      }
    }),
  };
}

async function scenario(t, createBackend) {
  const google = fakeGoogle();
  const { handler, expireSessions } = await createBackend(t, pushTo(google));
  const call = async (path, { method = 'GET', body, token, expected = 200 } = {}) => {
    const response = await handler(new Request(`https://api.example/api/v1${path}`, { method, body: body && JSON.stringify(body),
      headers: { 'X-AGAP-Gateway': options.gatewaySecret, ...(body ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}) } }));
    const data = response.status === 204 ? null : await response.json();
    assert.equal(response.status, expected, `${method} ${path} ${JSON.stringify(data)}`);
    return data;
  };
  const login = (username) => call('/auth/login', { method: 'POST',
    body: { username, password: 'test-password', device_id: `device-${username}` } });
  const { token: admin } = await login('admin');
  const create = (path, body) => call(path, { method: 'POST', token: admin, body, expected: 201 });
  const register = async (username, values = {}) => {
    const { user } = await call('/auth/register', { method: 'POST', expected: 201,
      body: { username, password: 'test-password', device_id: `device-${username}`, ...values } });
    await call(`/admin/users/${user.id}/verify`, { method: 'PUT', token: admin });
    return user.id;
  };
  const usePhone = ({ token }, phone, expected = 204) => call('/users/me/push-registration',
    { method: 'PUT', token, body: { installation_id: phone }, expected });

  const agency = await create('/agencies', { code: 'T-MED', name: 'Testing', type: 'MEDICAL', region_code: '05',
    province_code: '05', muni_code: '12', barangay_code: '01' });
  const addUnit = (name) => create('/rescue-units', { agency_id: agency.id, target_id: name, unit_callsign: name });
  const [unit, otherUnit] = [await addUnit('T-01'), await addUnit('T-02')];
  const uuid = '01d7da90-0f95-4653-9a16-419803290fec';
  const { id: incident } = await create('/incidents', { incident_uuid: uuid, target_id: { raw: `05-05-12-01::${uuid}` },
    incident_type: 'MEDICAL', latitude: 13, longitude: 123, sender_device_id: 'device-test' });
  /** Sends the unit, takes it back, and returns the phones that rang. */
  const rung = async () => {
    google.sent.length = 0;
    const { id } = await create(`/incidents/${incident}/dispatch`, { unit_id: unit.id });
    await call(`/incidents/${incident}/dispatches/${id}/status`, { method: 'PUT', token: admin, body: { status: 'CANCELLED' } });
    return google.sent.map((message) => message.fid).sort();
  };
  const member = (rescue_unit_id) => ({ role: 'RESPONDER', agency_id: agency.id, rescue_unit_id });
  const ana = await register('ana', member(unit.id));
  const ben = await register('ben', member(unit.id));
  await register('carl', member(otherUnit.id));
  await register('citizen');

  // Only a signed-in responder can have tasks.
  await usePhone({}, 'phone', 401);
  await usePhone({ token: admin }, 'phone', 403);
  await usePhone(await login('citizen'), 'phone', 403);
  const anaPhone = await login('ana');
  for (const wrong of [undefined, '', ' ', 5, 'x'.repeat(513)]) await usePhone(anaPhone, wrong, 400);
  assert.deepEqual(await rung(), [], 'nobody uses push yet');

  // Every phone of the unit rings, and no other. The message is the notification that the app also gets from the API.
  await usePhone(anaPhone, 'ana-phone');
  await usePhone(await login('ana'), 'ana-tablet');
  const benPhone = await login('ben');
  await usePhone(benPhone, 'ben-phone');
  await usePhone(await login('carl'), 'carl-phone');
  assert.deepEqual(await rung(), ['ana-phone', 'ana-tablet', 'ben-phone']);
  const { authorization, ...message } = google.sent.find((sent) => sent.fid === 'ana-phone');
  const [saved] = (await call('/notifications', { token: anaPhone.token })).filter((item) => item.type === 'DISPATCH_ASSIGNMENT');
  assert.equal(authorization, 'Bearer token-1');
  assert.deepEqual(message, { fid: 'ana-phone', android: { priority: 'HIGH', ttl: '14400s' }, data: {
    id: `${saved.id}`, user_id: `${ana}`, incident_id: `${incident}`, type: 'DISPATCH_ASSIGNMENT',
    payload: `Your unit T-01 has been dispatched to incident #${incident}`, sent_at: saved.sent_at } });

  // A renewed session still rings, and the app can send the same ID again.
  const renewed = await call('/auth/refresh', { method: 'POST', body: { refresh_token: anaPhone.refresh_token } });
  assert.deepEqual(await rung(), ['ana-phone', 'ana-tablet', 'ben-phone']);
  await usePhone(renewed, 'ana-phone');

  // AGAP was removed from the tablet. Firebase says so once, and it is not tried again.
  google.answers = await rung().then(() => google.sent.map(({ fid }) => fid === 'ana-tablet' ? 404 : 200));
  await rung();
  google.answers = [];
  assert.deepEqual(await rung(), ['ana-phone', 'ben-phone']);

  // Ben signs in on Ana's phone. Ana had signed out there without a connection, so the server did not know.
  const benOnAnasPhone = await login('ben');
  await usePhone(benOnAnasPhone, 'ana-phone');
  assert.deepEqual(await rung(), ['ana-phone', 'ben-phone']);
  assert.deepEqual(new Set(google.sent.map((sent) => sent.data.user_id)), new Set([`${ben}`]));

  // Signing out, an expired session and a suspended account all stop the ringing.
  await call('/auth/logout', { method: 'POST', token: benOnAnasPhone.token, body: { refresh_token: benOnAnasPhone.refresh_token }, expected: 204 });
  assert.deepEqual(await rung(), ['ben-phone']);
  await usePhone(renewed, 'ana-phone');
  assert.deepEqual(await rung(), ['ana-phone', 'ben-phone']);
  await expireSessions(ana);
  assert.deepEqual(await rung(), ['ben-phone']);
  await call(`/admin/users/${ben}/status`, { method: 'PUT', token: admin, body: { status: 'SUSPENDED' } });
  assert.deepEqual(await rung(), []);

  // The unit is sent, even when Firebase cannot be reached.
  await usePhone(await login('ana'), 'ana-phone');
  google.answers = Array(3).fill(new Error('No connection'));
  assert.deepEqual(await rung(), Array(3).fill('ana-phone'));
}

test('a task rings the phones of its unit, on PostgreSQL', async (t) => scenario(t, postgresBackend));

test('a task rings the phones of its unit, on Firestore', { skip: !process.env.FIRESTORE_EMULATOR_HOST },
  async (t) => scenario(t, firestoreBackend));

const task = (user_id) => ({ id: 7, user_id, incident_id: 3, type: 'DISPATCH_ASSIGNMENT', payload: 'Your unit is sent', sent_at: past });

/** The people 1, 2, … each have one phone: phone-1, phone-2, … */
function fakePhones() {
  const forgotten = [];
  return { forgotten, of: async (people) => people.map((person) => ({ user_id: person, phone: `phone-${person}` })),
    forget: async (phone) => { forgotten.push(phone); } };
}

function silenceErrors(t) {
  const lines = [];
  t.mock.method(console, 'error', (...values) => { lines.push(values.join(' ')); });
  return lines;
}

test('Google gets a signed request, and its access token is used again', async () => {
  for (const key of [serviceAccount, btoa(JSON.stringify(JSON.parse(serviceAccount)))]) {
    const google = fakeGoogle();
    const push = createPush(key, { fetch: google.fetch });
    await push.send([task(1), task(2)], fakePhones());
    await push.send([task(1)], fakePhones());
    assert.deepEqual(google.sent.map((sent) => sent.authorization), Array(3).fill('Bearer token-1'));
    assert.equal(google.assertions.length, 1);
    const [header, claims, signature] = google.assertions[0].split('.');
    assert.ok(verify('sha256', Buffer.from(`${header}.${claims}`), publicKey, Buffer.from(signature, 'base64url')));
    const read = (part) => JSON.parse(Buffer.from(part, 'base64url'));
    const { iat, exp, ...rest } = read(claims);
    assert.deepEqual(read(header), { alg: 'RS256', typ: 'JWT' });
    assert.deepEqual(rest, { iss: email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: 'https://oauth2.googleapis.com/token' });
    assert.ok(Math.abs(iat - Date.now() / 1000) < 5 && exp - iat === 3600);
  }
});

test('a send is tried again only when that can help', async (t) => {
  const errors = silenceErrors(t);
  for (const [answers, sends, tokens, forgotten] of [
    [[503, 429], 3, null, []],
    [[new Error('No connection')], 2, null, []],
    [[503, 503, 503, 503], 3, null, []],
    [[401], 2, ['Bearer token-1', 'Bearer token-2'], []],
    [[400], 1, null, []],
    [[404], 1, null, ['phone-1']],
  ]) {
    const google = fakeGoogle();
    const phones = fakePhones();
    google.answers = [...answers];
    await pushTo(google).send([task(1)], phones);
    assert.equal(google.sent.length, sends, String(answers));
    if (tokens) assert.deepEqual(google.sent.map((sent) => sent.authorization), tokens);
    assert.deepEqual(phones.forgotten, forgotten);
  }
  assert.deepEqual(errors, ['AGAP push failed HTTP 503 Refused', 'AGAP push failed HTTP 400 Refused']);
});

test('one phone that fails does not stop the others, and a database problem does not fail the dispatch', async (t) => {
  const errors = silenceErrors(t);
  const google = fakeGoogle();
  google.answers = [404, 200];
  await pushTo(google).send([task(1), task(2)], { ...fakePhones(), forget: async () => { throw new Error('Database is away'); } });
  assert.deepEqual(google.sent.map((sent) => sent.fid), ['phone-1', 'phone-2']);
  await pushTo(google).send([task(1)], { of: async () => { throw Object.assign(new Error('SELECT secret'), { code: '08006' }); } });
  assert.deepEqual(errors, ['AGAP push failed 08006']);
});

test('the administrator does not wait for Google where the platform allows it', async () => {
  const google = fakeGoogle();
  const later = [];
  await pushTo(google, { afterResponse: (work) => later.push(work) }).send([task(1)], fakePhones());
  assert.equal(google.sent.length, 0);
  await Promise.all(later);
  assert.equal(google.sent.length, 1);
});

test('without a key, or with a wrong one, nothing is sent and the key is not shown', async (t) => {
  const errors = silenceErrors(t);
  const google = fakeGoogle();
  const phones = { of: async () => assert.fail('No phone is looked up') };
  for (const key of [undefined, '', ' ', 'secret-text', '{"project_id":"secret-project"}', serviceAccount.slice(0, -20),
    JSON.stringify({ project_id: 'demo-agap', client_email: email, private_key: '' })]) {
    await createPush(key, { fetch: google.fetch }).send([task(1)], phones);
  }
  assert.equal(google.sent.length, 0);
  assert.equal(errors.length, 4);
  assert.ok(errors.every((line) => line.startsWith('AGAP push is off') && !line.includes('secret')));
});

test('an API without push has no address to register a phone', async () => {
  const handler = createApi({ ...options, gatewaySecret: null, provider: 'test', getDatabase: () => ({
    execute: async () => ({ rows: [{ id: 1, role: 'RESPONDER', account_status: 'APPROVED' }], rowsAffected: 0 }) }) });
  const response = await handler(new Request('https://api.example/api/v1/users/me/push-registration', { method: 'PUT',
    headers: { Authorization: `Bearer ${'a'.repeat(64)}`, 'Content-Type': 'application/json' }, body: '{"installation_id":"phone"}' }));
  assert.equal(response.status, 404);
});
