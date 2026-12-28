import { deny } from './access.mjs';
import { bearer, hash } from './auth.mjs';
import { HttpError, marks, noContent, now, query, readBody, rows, string } from './http.mjs';

/*
 * Android lets AGAP sleep in the background, where it looks for new tasks only about every 15 minutes.
 * Firebase Cloud Messaging (FCM) wakes a responder's phone at once.
 */

export const registrationPath = '/users/me/push-registration';
const tokenUrl = 'https://oauth2.googleapis.com/token';
/** What a phone needs to ring and open the task. No name, place or kind of emergency goes through Google. */
const sentFields = ['id', 'user_id', 'incident_id', 'type', 'payload', 'sent_at'];
/** A phone without a signal still rings when it is back within four hours. */
const keepFor = '14400s';

const utf8 = (text) => new TextEncoder().encode(text);
const base64url = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)))
  .replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
const report = (problem) => console.error('AGAP push failed', problem);

/** Accepts the key file as Firebase gives it, or that file in base64. */
function readKey(value) {
  const text = value?.trim();
  if (!text) return null;
  try {
    const { project_id: project, client_email: email, private_key: pem } = JSON.parse(text.startsWith('{') ? text : atob(text));
    const der = Uint8Array.from(atob(pem.replace(/-----[A-Z ]+-----|\s/g, '')), (character) => character.charCodeAt(0));
    if (project && email && der.length) return { project, email, der };
  } catch {
    // Reported below. The error itself could show a part of the key.
  }
  console.error('AGAP push is off: AGAP_FCM_SERVICE_ACCOUNT is not the key file of a Firebase service account');
  return null;
}

async function signedClaims({ email, der }) {
  const algorithm = { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' };
  const signingKey = await crypto.subtle.importKey('pkcs8', der, algorithm, false, ['sign']);
  const issued = Math.floor(Date.now() / 1000);
  const claims = { iss: email, scope: 'https://www.googleapis.com/auth/firebase.messaging', aud: tokenUrl, iat: issued, exp: issued + 3600 };
  const unsigned = [{ alg: 'RS256', typ: 'JWT' }, claims].map((part) => base64url(utf8(JSON.stringify(part)))).join('.');
  return `${unsigned}.${base64url(await crypto.subtle.sign(algorithm, signingKey, utf8(unsigned)))}`;
}

/**
 * Rings the phones of the people who got a task. Without a key nothing is sent, and phones find the task at their next check.
 * @param {string | undefined} serviceAccount
 * @param {{ afterResponse?: (work: Promise<unknown>) => void, fetch?: typeof globalThis.fetch, retryAfterMs?: number[] }} [options]
 *   `afterResponse` keeps the platform running for work that the administrator does not have to wait for.
 */
export function createPush(serviceAccount, { afterResponse, fetch = globalThis.fetch, retryAfterMs = [1_000, 5_000] } = {}) {
  const key = readKey(serviceAccount);
  let access = null;

  async function requestToken() {
    const response = await fetch(tokenUrl, {
      method: 'POST', signal: AbortSignal.timeout(10_000),
      body: new URLSearchParams({ grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: await signedClaims(key) }),
    });
    if (!response.ok) throw new Error(`Google refused the service account key: HTTP ${response.status}`);
    return (await response.json()).access_token;
  }

  function accessToken() {
    // Google's tokens last an hour.
    if (!access || access.until < Date.now()) access = { token: requestToken(), until: Date.now() + 50 * 60_000 };
    return access.token;
  }

  /** Returns false when AGAP is no longer registered on this phone. */
  async function ring(phone, task) {
    for (let attempt = 0; ; attempt++) {
      let problem;
      let retry = true;
      try {
        const response = await fetch(`https://fcm.googleapis.com/v1/projects/${key.project}/messages:send`, {
          method: 'POST', signal: AbortSignal.timeout(10_000),
          headers: { Authorization: `Bearer ${await accessToken()}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({ message: {
            fid: phone, android: { priority: 'HIGH', ttl: keepFor },
            data: Object.fromEntries(sentFields.map((field) => [field, String(task[field])])),
          } }),
        });
        const answer = await response.json().catch(() => null);
        if (response.ok) return true;
        if (response.status === 404) return false;
        problem = `HTTP ${response.status} ${answer?.error?.message ?? ''}`.trim();
        retry = [401, 429].includes(response.status) || response.status >= 500;
      } catch (error) {
        problem = error.message;
      }
      access = null;
      if (!retry || attempt === retryAfterMs.length) {
        report(problem);
        return true;
      }
      await new Promise((resolve) => setTimeout(resolve, retryAfterMs[attempt]));
    }
  }

  async function deliver(tasks, phones) {
    const signedIn = await phones.of(tasks.map((task) => task.user_id));
    await Promise.allSettled(signedIn.map(async ({ user_id: person, phone }) => {
      if (!await ring(phone, tasks.find((task) => task.user_id === person))) await phones.forget(phone);
    }));
  }

  return {
    /** Never fails, because the task is already saved. `tasks` are new rows of the notifications table. */
    async send(tasks, phones) {
      if (!key || !tasks.length) return;
      const work = deliver(tasks, phones).catch((error) => report(error.code || error.name));
      if (afterResponse) afterResponse(work);
      else await work;
    },
  };
}

export async function readRegistration(request, user) {
  if (user.role !== 'RESPONDER') deny('Only responders get tasks');
  return string((await readBody(request)).installation_id, 'installation_id', 512);
}

export const sqlPhones = (db) => ({
  of: (people) => rows(db, `SELECT user_id, push_installation_id AS phone FROM hosted_sessions
    WHERE push_installation_id IS NOT NULL AND refresh_expires_at > ? AND user_id IN (${marks(people)})`, [now(), ...people]),
  forget: (phone) => query(db, 'UPDATE hosted_sessions SET push_installation_id = NULL WHERE push_installation_id = ?', [phone]),
});

export async function pushRoute(path, request, db, user, _params, push) {
  if (!push || path !== registrationPath || request.method !== 'PUT') return;
  const phone = await readRegistration(request, user);
  const session = await hash(bearer(request));
  const [, registered] = await db.batch([
    // Someone who signed out on this phone without a connection still has a session here.
    { sql: 'UPDATE hosted_sessions SET push_installation_id = NULL WHERE push_installation_id = ? AND access_hash <> ?', args: [phone, session] },
    { sql: 'UPDATE hosted_sessions SET push_installation_id = ? WHERE access_hash = ?', args: [phone, session] },
  ], 'write');
  if (!registered.rowsAffected) throw new HttpError(401, 'Invalid or expired session');
  return noContent();
}
