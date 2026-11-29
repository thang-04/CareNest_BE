import { pathToFileURL } from 'node:url';
import { adminLogin, validateOrigin } from './bootstrap.mjs';
import { createPwaClient } from './pwa-client.mjs';

const clientId = 'carenest-pwa';

export function planPwaClient(existingClients, expected) {
  if (!expected || expected.clientId !== clientId) throw new Error('PWA realm definition is missing');
  const existing = existingClients.find((entry) => entry.clientId === clientId);
  if (!existing) return { action: 'create', clientId };
  const fields = ['name', 'enabled', 'publicClient', 'standardFlowEnabled', 'implicitFlowEnabled',
    'directAccessGrantsEnabled', 'serviceAccountsEnabled', 'redirectUris', 'webOrigins'];
  const same = fields.every((field) => JSON.stringify(existing[field]) === JSON.stringify(expected[field]))
    && existing.attributes?.['pkce.code.challenge.method'] === 'S256'
    && existing.protocolMappers?.some((mapper) => mapper.name === 'carenest-api-audience'
      && mapper.config?.['included.custom.audience'] === 'carenest-api');
  if (!same) throw new Error('Existing PWA client differs from the reviewed definition; inspect manually');
  return { action: 'unchanged', clientId };
}

export async function syncPwaClient({ baseUrl, realm = 'carenest', adminToken, apply = false }) {
  baseUrl = validateOrigin(baseUrl);
  if (!/^[A-Za-z0-9_-]+$/.test(realm)) throw new Error('Invalid realm name');
  if (!adminToken) throw new Error('Admin token required');
  const definition = createPwaClient('https://app-dev.carenest.edu.vn');
  const root = `${baseUrl}/admin/realms/${realm}/clients`;
  const list = await fetch(`${root}?clientId=${clientId}`, {
    headers: { Authorization: `Bearer ${adminToken}` }, signal: AbortSignal.timeout(10000),
  });
  if (!list.ok) throw new Error(`Keycloak client lookup returned ${list.status}`);
  const matches = await list.json();
  const existing = [];
  for (const match of matches.filter((entry) => entry.clientId === clientId)) {
    const detail = await fetch(`${root}/${match.id}`, {
      headers: { Authorization: `Bearer ${adminToken}` }, signal: AbortSignal.timeout(10000),
    });
    if (!detail.ok) throw new Error(`Keycloak client detail returned ${detail.status}`);
    const client = await detail.json();
    const mappers = await fetch(`${root}/${match.id}/protocol-mappers/models`, {
      headers: { Authorization: `Bearer ${adminToken}` }, signal: AbortSignal.timeout(10000),
    });
    if (!mappers.ok) throw new Error(`Keycloak mapper lookup returned ${mappers.status}`);
    existing.push({ ...client, protocolMappers: await mappers.json() });
  }
  const preview = planPwaClient(existing, definition);
  if (!apply || preview.action === 'unchanged') return { ...preview, applied: false };
  const created = await fetch(root, {
    method: 'POST',
    headers: { Authorization: `Bearer ${adminToken}`, 'Content-Type': 'application/json' },
    body: JSON.stringify(definition), signal: AbortSignal.timeout(10000),
  });
  if (created.status !== 201) throw new Error(`Keycloak client creation returned ${created.status}`);
  return { ...preview, applied: true };
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  try {
    const baseUrl = process.env.KEYCLOAK_URL || 'http://localhost:18322';
    const adminToken = await adminLogin(baseUrl, process.env.KC_BOOTSTRAP_ADMIN_USERNAME,
      process.env.KC_BOOTSTRAP_ADMIN_PASSWORD);
    console.log(JSON.stringify(await syncPwaClient({ baseUrl, adminToken,
      realm: process.env.KEYCLOAK_REALM || 'carenest', apply: process.argv.includes('--apply') })));
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
