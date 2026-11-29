import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { planPwaClient, syncPwaClient } from './sync-pwa-client.mjs';
import { createPwaClient } from './pwa-client.mjs';

test('PWA client sync creates only the dedicated client when missing', async () => {
  const expected = createPwaClient('https://app-dev.carenest.edu.vn');
  assert.deepEqual(planPwaClient([], expected), { action: 'create', clientId: 'carenest-pwa' });
  assert.deepEqual(planPwaClient([expected], expected), { action: 'unchanged', clientId: 'carenest-pwa' });
});

test('PWA client sync refuses to overwrite an unexpected existing client', async () => {
  const expected = createPwaClient('https://app-dev.carenest.edu.vn');
  assert.throws(() => planPwaClient([{ ...expected, name: 'Other owner' }], expected));
  assert.throws(() => planPwaClient([{ ...expected, redirectUris: ['https://wrong.example'] }], expected));
});

test('PWA client sync previews without writing and creates only on apply', async (t) => {
  let creations = 0;
  const server = createServer((request, response) => {
    if (request.method === 'GET' && request.url === '/admin/realms/carenest/clients?clientId=carenest-pwa') {
      response.setHeader('Content-Type', 'application/json');
      response.end('[]');
    } else if (request.method === 'POST' && request.url === '/admin/realms/carenest/clients') {
      creations++;
      response.statusCode = 201;
      response.end();
    } else {
      response.statusCode = 404;
      response.end();
    }
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise((resolve) => server.close(resolve)));
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  assert.deepEqual(await syncPwaClient({ baseUrl, adminToken: 'test' }),
    { action: 'create', clientId: 'carenest-pwa', applied: false });
  assert.equal(creations, 0);
  assert.deepEqual(await syncPwaClient({ baseUrl, adminToken: 'test', apply: true }),
    { action: 'create', clientId: 'carenest-pwa', applied: true });
  assert.equal(creations, 1);
});
