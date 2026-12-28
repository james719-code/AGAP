import { bearer, hash } from './auth.mjs';
import { eq } from './firestore-auth.mjs';
import { HttpError, noContent, now } from './http.mjs';
import { readRegistration, registrationPath } from './push.mjs';

async function forget(tx, phone, except = null) {
  for (const session of await tx.list('hosted_sessions', { where: [eq('push_installation_id', phone)] })) {
    if (session.access_hash !== except) await tx.update('hosted_sessions', session, { push_installation_id: null });
  }
}

async function phonesOf(db, person) {
  const [user, sessions] = await Promise.all([
    db.get('users', person), db.list('hosted_sessions', { where: [eq('user_id', person)] }),
  ]);
  return sessions.filter((session) => session.push_installation_id && session.refresh_expires_at > now() &&
    (session.session_version ?? 0) === (user?.session_version ?? 0))
    .map((session) => ({ user_id: person, phone: session.push_installation_id }));
}

export const firestorePhones = (db) => ({
  of: async (people) => (await Promise.all(people.map((person) => phonesOf(db, person)))).flat(),
  forget: (phone) => db.transaction((tx) => forget(tx, phone)),
});

export async function firestorePushRoute(path, request, db, user, _params, push) {
  if (!push || path !== registrationPath || request.method !== 'PUT') return;
  const phone = await readRegistration(request, user);
  const current = await hash(bearer(request));
  await db.transaction(async (tx) => {
    const session = await tx.get('hosted_sessions', current);
    if (!session) throw new HttpError(401, 'Invalid or expired session');
    // Someone who signed out on this phone without a connection still has a session here.
    await forget(tx, phone, current);
    await tx.update('hosted_sessions', session, { push_installation_id: phone });
  });
  return noContent();
}
