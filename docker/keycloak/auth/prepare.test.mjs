import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { createAuthRealm } from './prepare.mjs';

test('opt-in realm preserves base clients, PKCE and native flow creation', async () => {
  const base = JSON.parse(await readFile(new URL('../import/carenest-realm.json', import.meta.url), 'utf8'));
  const before = structuredClone(base);
  const output = createAuthRealm(base);
  assert.deepEqual(base, before);
  assert.deepEqual(output.clients.slice(0, base.clients.length), base.clients);
  assert.equal(output.authenticationFlows, base.authenticationFlows);
  const gateway = output.clients.at(-1);
  assert.equal(gateway.enabled, false);
  assert.equal(gateway.publicClient, false);
  assert.equal(gateway.standardFlowEnabled, false);
  assert.equal(gateway.serviceAccountsEnabled, false);
  assert.equal(output.emailTheme, 'carenest-auth');
});

test('refuses to silently overwrite an existing gateway definition', () => {
  assert.throws(() => createAuthRealm({ clients: [{ clientId: 'carenest-auth-gateway' }] }), /already exists/);
});

test('PWA has a dedicated public PKCE client limited to the dev origin', async () => {
  const realm = JSON.parse(await readFile(new URL('../import/carenest-realm.json', import.meta.url), 'utf8'));
  assert.equal(realm.clients.some((client) => client.clientId === 'carenest-pwa'), false);
  assert.equal(createAuthRealm(realm).clients.some((client) => client.clientId === 'carenest-pwa'), false);
  const pwa = createAuthRealm(realm, { pwaOrigin: 'https://app-dev.carenest.edu.vn' })
    .clients.find((client) => client.clientId === 'carenest-pwa');
  assert.ok(pwa);
  assert.equal(pwa.publicClient, true);
  assert.equal(pwa.standardFlowEnabled, true);
  assert.equal(pwa.directAccessGrantsEnabled, false);
  assert.deepEqual(pwa.redirectUris, ['https://app-dev.carenest.edu.vn/oauth/callback']);
  assert.deepEqual(pwa.webOrigins, ['https://app-dev.carenest.edu.vn']);
  assert.equal(pwa.attributes['pkce.code.challenge.method'], 'S256');
  assert.ok(pwa.protocolMappers.some((mapper) => mapper.config['included.custom.audience'] === 'carenest-api'));
});

test('Mobile gateway is private and disabled without changing public PKCE clients', async () => {
  const base = JSON.parse(await readFile(new URL('../import/carenest-realm.json', import.meta.url), 'utf8'));
  const output = createAuthRealm(base, { pwaOrigin: 'https://app-dev.carenest.edu.vn' });
  const mobile = output.clients.find((client) => client.clientId === 'carenest-mobile-gateway');
  assert.ok(mobile);
  assert.equal(mobile.enabled, false);
  assert.equal(mobile.publicClient, false);
  assert.equal(mobile.standardFlowEnabled, false);
  assert.equal(mobile.directAccessGrantsEnabled, true);
  assert.equal(output.clients.find((client) => client.clientId === 'carenest-mobile').directAccessGrantsEnabled, false);
  assert.equal(output.clients.find((client) => client.clientId === 'carenest-pwa').directAccessGrantsEnabled, false);
});
