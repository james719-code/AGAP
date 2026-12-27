/**
 * Asks the active backend to raise missed check-ins. Follows AGAP_BACKEND, so the standby
 * and a backend under maintenance are left alone.
 */
export async function sendWorkerRun(env, upstreamFetch = fetch) {
  const origin = { supabase: env.AGAP_SUPABASE_ORIGIN, firestore: env.AGAP_FIRESTORE_ORIGIN }[env.AGAP_BACKEND];
  if (env.AGAP_BACKEND === 'maintenance') return;
  if (!origin || !env.AGAP_GATEWAY_SECRET) throw new Error('AGAP backend configuration is missing');
  const target = new URL(origin);
  if (target.protocol !== 'https:') throw new Error('AGAP backend configuration is invalid');
  target.pathname = `${target.pathname.replace(/\/$/, '')}/internal/check-in-timers/run`;
  const response = await upstreamFetch(target, {
    method: 'POST', redirect: 'manual',
    headers: { 'X-AGAP-Gateway': env.AGAP_GATEWAY_SECRET, ...(env.AGAP_BACKEND === 'supabase' ? { 'x-region': 'ap-southeast-1' } : {}) },
  });
  if (!response.ok) throw new Error(`Check-in timer run failed with HTTP ${response.status}`);
}
