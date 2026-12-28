import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

/** The Cloudflare Pages project that serves the Command Center. */
export const webProject = 'agap-ph';

function requireSetting(env, key) {
  if (!env[key]?.trim()) throw new Error(`Missing Actions setting ${key}`);
  return env[key];
}

function httpsUrl(value, key) {
  const url = new URL(value);
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) throw new Error(`Invalid ${key}`);
  return url;
}

/** The key file that lets the API ring phones through Firebase, or null when push is not set up. */
function firebaseKey(env) {
  if (!env.AGAP_FCM_SERVICE_ACCOUNT?.trim()) return null;
  try {
    const key = JSON.parse(env.AGAP_FCM_SERVICE_ACCOUNT);
    if (key.project_id && key.client_email && key.private_key.includes('-----BEGIN PRIVATE KEY-----')) return key;
  } catch {
    // The message below must not show any of the key.
  }
  throw new Error('AGAP_FCM_SERVICE_ACCOUNT must be the whole private key file from Firebase');
}

export function productionConfig(env) {
  const api = httpsUrl(requireSetting(env, 'AGAP_API_URL'), 'AGAP_API_URL');
  if (api.pathname !== '/api/v1') throw new Error('AGAP_API_URL must end in /api/v1');
  const origins = requireSetting(env, 'AGAP_ALLOWED_ORIGINS').split(',').map(s => s.trim());
  for (const origin of origins) {
    if (httpsUrl(origin, 'AGAP_ALLOWED_ORIGINS').origin !== origin) throw new Error('Allowed origins must not have a path or trailing slash');
  }
  const backend = env.AGAP_BACKEND || 'supabase';
  if (!['supabase', 'firestore', 'maintenance'].includes(backend)) throw new Error('Invalid AGAP_BACKEND');
  if (backend === 'firestore') httpsUrl(requireSetting(env, 'AGAP_FIRESTORE_ORIGIN'), 'AGAP_FIRESTORE_ORIGIN');
  const project = requireSetting(env, 'SUPABASE_PROJECT_ID');
  if (!/^[a-z0-9]{20}$/.test(project)) throw new Error('Invalid SUPABASE_PROJECT_ID');
  return { api, origins, backend, project, firestore: env.AGAP_FIRESTORE_ORIGIN || '' };
}

export function validate(env) {
  const config = productionConfig(env);
  if (env.DEPLOY_SUPABASE === 'true') {
    for (const key of ['SUPABASE_ACCESS_TOKEN', 'SUPABASE_DB_PASSWORD', 'AGAP_GATEWAY_SECRET', 'AGAP_POSTGRES_URL', 'AGAP_POSTGRES_CA_PEM']) requireSetting(env, key);
    const db = new URL(env.AGAP_POSTGRES_URL);
    if (!['postgres:', 'postgresql:'].includes(db.protocol) || !db.password || db.username !== `agap_api.${config.project}` || db.port !== '6543' || db.pathname !== '/postgres') {
      throw new Error('AGAP_POSTGRES_URL must use the dedicated agap_api transaction pooler login for this project');
    }
    if (!env.AGAP_POSTGRES_CA_PEM.includes('-----BEGIN CERTIFICATE-----')) throw new Error('Invalid AGAP_POSTGRES_CA_PEM');
    firebaseKey(env);
  }
  if (env.DEPLOY_CLOUDFLARE === 'true' || env.DEPLOY_WEB === 'true') {
    for (const key of ['CLOUDFLARE_API_TOKEN', 'CLOUDFLARE_ACCOUNT_ID']) requireSetting(env, key);
    if (!/^[a-f0-9]{32}$/i.test(env.CLOUDFLARE_ACCOUNT_ID)) throw new Error('Invalid CLOUDFLARE_ACCOUNT_ID');
  }
  if (env.DEPLOY_CLOUDFLARE === 'true') requireSetting(env, 'AGAP_GATEWAY_SECRET');
  if ((env.DEPLOY_SUPABASE === 'true' || env.DEPLOY_CLOUDFLARE === 'true') && env.AGAP_GATEWAY_SECRET.length < 32) {
    throw new Error('AGAP_GATEWAY_SECRET must be at least 32 characters');
  }
  if (env.DEPLOY_WEB === 'true') {
    if (env.AGAP_API_PROVIDER && env.AGAP_API_PROVIDER !== 'cloudflare') throw new Error('Production web must use Cloudflare');
    webOrigin(config);
  }
  return config;
}

export function gatewayConfig(env) {
  const config = productionConfig(env);
  const base = readFileSync('wrangler.gateway.toml', 'utf8').split(/^\[vars\]/m)[0];
  const vars = {
    AGAP_BACKEND: config.backend,
    AGAP_ALLOWED_ORIGINS: config.origins.join(','),
    AGAP_SUPABASE_ORIGIN: `https://${config.project}.supabase.co/functions/v1/agap-postgres`,
    AGAP_FIRESTORE_ORIGIN: config.firestore,
  };
  writeFileSync('wrangler.gateway.local.toml', base + '[vars]\n' + Object.entries(vars).map(([key, value]) => `${key} = ${JSON.stringify(value)}\n`).join(''));
  writeFileSync(join(requireSetting(env, 'RUNNER_TEMP'), 'agap-worker-secrets.json'), JSON.stringify({ AGAP_GATEWAY_SECRET: requireSetting(env, 'AGAP_GATEWAY_SECRET') }), { mode: 0o600 });
}

export function supabaseSecrets(env) {
  const keys = ['AGAP_GATEWAY_SECRET', 'AGAP_POSTGRES_URL', 'AGAP_POSTGRES_CA_PEM'];
  let data = keys.map(key => `${key}=${JSON.stringify(requireSetting(env, key))}`).join('\n') + '\n';
  const push = firebaseKey(env);
  // In base64, because the Supabase CLI would change the quotes and line breaks inside this JSON.
  if (push) data += `AGAP_FCM_SERVICE_ACCOUNT=${Buffer.from(JSON.stringify(push)).toString('base64')}\n`;
  writeFileSync(join(requireSetting(env, 'RUNNER_TEMP'), 'agap-supabase.env'), data, { mode: 0o600 });
}

/**
 * The website address: the first allowed origin. Checked before release, so the site is
 * never published at an address the API would refuse.
 */
export function webOrigin(config) {
  const { origin, hostname } = new URL(config.origins[0]);
  if (/\.(vercel\.app|workers\.dev|pages\.dev)$/.test(hostname) && hostname !== `${webProject}.pages.dev`) {
    throw new Error(`The first AGAP_ALLOWED_ORIGINS entry must be the Cloudflare website: https://${webProject}.pages.dev or a custom domain`);
  }
  return origin;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    switch (process.argv[2]) {
      case 'validate': validate(process.env); break;
      case 'gateway': gatewayConfig(process.env); break;
      case 'supabase': supabaseSecrets(process.env); break;
      default: throw new Error('Unknown deployment configuration command');
    }
  } catch (error) {
    console.error(`::error::${error.message}`);
    process.exitCode = 1;
  }
}
