import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { productionConfig, validate, webOrigin, webProject } from '../deploy-config.mjs';

const env = {
  AGAP_API_URL: 'https://agap-gateway.example.workers.dev/api/v1',
  AGAP_ALLOWED_ORIGINS: 'https://agap-ph.pages.dev,https://agap-bicol.vercel.app',
  SUPABASE_PROJECT_ID: 'abcdefghijklmnopqrst',
  CLOUDFLARE_API_TOKEN: 'test-only', CLOUDFLARE_ACCOUNT_ID: 'a'.repeat(32),
};

test('production config reads the website address and validates gateway URL', () => {
  assert.equal(webOrigin(productionConfig(env)), 'https://agap-ph.pages.dev');
  assert.equal(productionConfig(env).backend, 'supabase');
  assert.throws(() => productionConfig({ ...env, AGAP_API_URL: 'https://example.com' }), /api\/v1/);
  assert.throws(() => productionConfig({ ...env, AGAP_ALLOWED_ORIGINS: 'https://agap-bicol.vercel.app/' }), /trailing slash/);
});

test('deploy preflight rejects missing secrets only for affected provider', () => {
  assert.doesNotThrow(() => validate({ ...env, DEPLOY_WEB: 'true' }));
  assert.throws(() => validate({ ...env, DEPLOY_SUPABASE: 'true' }), /SUPABASE_ACCESS_TOKEN/);
  assert.throws(() => validate({ ...env, DEPLOY_CLOUDFLARE: 'true' }), /AGAP_GATEWAY_SECRET/);
  for (const target of ['DEPLOY_WEB', 'DEPLOY_CLOUDFLARE']) {
    assert.throws(() => validate({ ...env, CLOUDFLARE_API_TOKEN: '', [target]: 'true' }), /CLOUDFLARE_API_TOKEN/);
  }
});

test('Supabase deploy requires matching project, application role, TLS CA, and gateway secret', () => {
  const hosted = {
    ...env, DEPLOY_SUPABASE: 'true', SUPABASE_ACCESS_TOKEN: 'test', SUPABASE_DB_PASSWORD: 'test',
    AGAP_GATEWAY_SECRET: 'a'.repeat(64), AGAP_POSTGRES_CA_PEM: '-----BEGIN CERTIFICATE-----\nexample\n-----END CERTIFICATE-----',
    AGAP_POSTGRES_URL: `postgresql://agap_api.${env.SUPABASE_PROJECT_ID}:test@pooler.example:6543/postgres`,
  };
  assert.doesNotThrow(() => validate(hosted));
  assert.throws(() => validate({ ...hosted, AGAP_POSTGRES_URL: hosted.AGAP_POSTGRES_URL.replace('agap_api.', 'postgres.') }), /dedicated agap_api/);
  assert.throws(() => validate({ ...hosted, AGAP_GATEWAY_SECRET: 'short' }), /at least 32/);
});

test('website is only published at an address the API accepts', () => {
  const web = (origins) => () => validate({ ...env, DEPLOY_WEB: 'true', AGAP_ALLOWED_ORIGINS: origins });
  assert.throws(web('https://agap-bicol.vercel.app'), /Cloudflare website/);
  assert.throws(web('https://agap-bicol.vercel.app,https://agap-ph.pages.dev'), /Cloudflare website/);
  assert.throws(web('https://another-name.pages.dev'), /Cloudflare website/);
  assert.doesNotThrow(web('https://agap.example'));
});

test('the workflow publishes to the project whose address is checked', () => {
  const workflow = readFileSync(new URL('../../../.github/workflows/ci.yml', import.meta.url), 'utf8').replaceAll('\r\n', '\n');
  const projects = [...workflow.matchAll(/--project-name (\S+)/g)].map((match) => match[1]);
  assert.ok(projects.length);
  assert.deepEqual([...new Set(projects)], [webProject]);
  // Pages treats a functions/ folder where it runs as server code, and the root one is the hosted API.
  assert.match(workflow, /working-directory: frontend\n(?:(?!- name:).*\n)*?.*pages deploy dist /);
});
