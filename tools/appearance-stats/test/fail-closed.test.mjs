import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.mjs';
import { BASE, accessContext, fixture, localLimiter, post, report } from './local-d1.mjs';

const fetchStats = (env, ctx = accessContext()) => worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx);

test('global write budget is checked once before installation budget and before SQL for both write paths', async t => {
  const { env, calls } = fixture(t);
  env.WRITE_LIMITER = localLimiter({ success: false });
  for (const path of ['/v1/appearance', '/v1/opt-out']) {
    const payload = path.endsWith('opt-out') ? { installation_id: report().installation_id, sequence: 1 } : report();
    const response = await worker.fetch(post(path, payload), env, {});
    assert.equal(response.status, 429);
    assert.equal(response.headers.get('Retry-After'), '60');
  }
  assert.deepEqual(env.WRITE_LIMITER.calls, [{ key: 'all-writes' }, { key: 'all-writes' }]);
  assert.equal(env.INSTALL_LIMITER.calls.length, 0);
  assert.equal(calls.length, 0);
});

test('installation budget denial does not issue a D1 write and uses only HMAC key', async t => {
  const { env, calls } = fixture(t);
  env.INSTALL_LIMITER = localLimiter({ success: false });
  const response = await worker.fetch(post('/v1/appearance', report()), env, {});
  assert.equal(response.status, 429);
  assert.equal(response.headers.get('Retry-After'), '60');
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 1);
  assert.match(env.INSTALL_LIMITER.calls[0].key, /^[0-9a-f]{64}$/);
});

test('limiter errors and malformed limiter replies fail closed with 503 and do not leak errors', async t => {
  for (const binding of ['WRITE_LIMITER', 'INSTALL_LIMITER']) {
    for (const result of [new Error('private-limiter-error-owner@example.test'), undefined, {}, { success: 'true' }]) {
      const { env, calls } = fixture(t);
      env[binding] = result === undefined ? { async limit() { return undefined; } } : localLimiter(result);
      let response;
      await assert.doesNotReject(async () => { response = await worker.fetch(post('/v1/appearance', report()), env, {}); });
      assert.equal(response.status, 503, binding);
      assert.ok(!(await response.text()).includes('private-limiter-error'));
      assert.equal(calls.length, 0);
    }
  }
});

test('missing or unusable bindings fail closed, with Access rejection still taking priority', async t => {
  for (const binding of ['DB', 'IDENTITY_SALT', 'WRITE_LIMITER', 'INSTALL_LIMITER']) {
    const { env, calls } = fixture(t);
    delete env[binding];
    for (const makeRequest of [
      () => worker.fetch(post('/v1/appearance', report()), env, {}),
      () => worker.fetch(post('/v1/opt-out', { installation_id: report().installation_id, sequence: 1 }), env, {}),
      () => fetchStats(env),
      () => worker.fetch(new Request(BASE + '/healthz'), env, {}),
    ]) {
      let response;
      await assert.doesNotReject(async () => { response = await makeRequest(); });
      assert.equal(response.status, 503, binding);
    }
    assert.equal((await fetchStats(env, {})).status, 403);
    assert.equal(calls.length, 0);
  }
  for (const broken of [
    { DB: {} }, { WRITE_LIMITER: {} }, { INSTALL_LIMITER: {} },
    { IDENTITY_SALT: '' }, { IDENTITY_SALT: 42 }, { IDENTITY_SALT: ' '.repeat(32) },
  ]) {
    const { env } = fixture(t);
    Object.assign(env, broken);
    assert.equal((await worker.fetch(post('/v1/appearance', report()), env, {})).status, 503);
  }
});

test('database failures are generic 503 on reads and writes, never fabricated zero stats', async t => {
  const { env } = fixture(t);
  for (const db of [
    { prepare() { throw new Error('secret database internals'); } },
    { prepare() { return { bind() { return this; }, async run() { return { success: false }; }, async first() { return null; } }; } },
    { prepare() { return { bind() { return this; }, async run() { throw new Error('secret database internals'); }, async first() { throw new Error('secret database internals'); } }; } },
  ]) {
    env.DB = db;
    for (const request of [post('/v1/appearance', report()), post('/v1/opt-out', { installation_id: report().installation_id, sequence: 1 }), new Request(BASE + '/admin/api/stats')]) {
      let response;
      await assert.doesNotReject(async () => { response = await worker.fetch(request, env, accessContext()); });
      assert.equal(response.status, 503);
      const body = await response.text();
      assert.ok(!body.includes('database internals'));
      assert.ok(!body.includes('"total"'));
    }
  }
});

test('bad aggregate shape fails closed and extra DB fields never escape the API', async t => {
  const { env } = fixture(t);
  const group = { appearance: 'classic', version_name: null, bottom_bar_style: null, tablet_mode: null, tablet_split: null, home_layout: null,
    predictive_back: null, auto_clear_cache: null, board_tabs: null, auto_check_updates: null, count: 1, total: 1, groups: 1 };
  const fakeDB = results => ({ prepare() { return { bind() { return this; }, async run() { return { success: true }; } }; },
    async batch(statements) { return statements.map((_, index) => index === 0 ? { success: true, results } : { success: true, results: [] }); } });
  for (const results of [null, {}, [null], [{}], [{ ...group, total: 2 }], [{ ...group, count: -1 }], [{ ...group, count: '1' }]]) {
    env.DB = fakeDB(results);
    assert.equal((await fetchStats(env)).status, 503);
  }
  env.DB = fakeDB([{ ...group, id_hash: 'private-row-detail' }]);
  const response = await fetchStats(env);
  assert.equal(response.status, 200);
  assert.ok(!(await response.text()).includes('id_hash'));
});

test('cron fails loudly without successful D1 cleanup so runtime marks a failed invocation', async t => {
  const { env } = fixture(t);
  for (const db of [undefined, {}, { prepare() { throw new Error('private-database-error'); } }, { prepare() { return { bind() { return this; }, async run() { return { success: false }; } }; } }]) {
    env.DB = db;
    await assert.rejects(worker.scheduled({}, env, {}), /Scheduled cleanup failed/);
  }
});

test('root redirects locally; healthz reveals no counts; methods have no CORS or write/admin shortcut', async t => {
  const { env, calls } = fixture(t);
  const root = await worker.fetch(new Request(BASE + '/'), env, {});
  assert.equal(root.status, 302);
  assert.equal(root.headers.get('Location'), '/admin');
  const health = await worker.fetch(new Request(BASE + '/healthz'), env, {});
  assert.equal(health.status, 200);
  assert.equal(await health.text(), 'healthy');
  for (const path of ['/v1/appearance', '/v1/opt-out']) {
    const response = await worker.fetch(new Request(BASE + path), env, {});
    assert.equal(response.status, 405);
    assert.equal(response.headers.get('Allow'), 'POST');
    const preflight = await worker.fetch(new Request(BASE + path, { method: 'OPTIONS', headers: { Origin: 'https://attacker.example' } }), env, {});
    assert.equal(preflight.status, 405);
    assert.equal(preflight.headers.get('Access-Control-Allow-Origin'), null);
  }
  for (const path of ['/admin/api/stats', '/admin/cleanup', '/admin/api/users']) {
    assert.equal((await worker.fetch(new Request(BASE + path, { method: 'POST' }), env, {})).status, 403);
    const authenticated = await worker.fetch(new Request(BASE + path, { method: 'POST' }), env, accessContext());
    assert.ok([404, 405].includes(authenticated.status));
  }
  for (const path of ['/stats', '/v1/stats', '/adminish', '/v1/appearance/']) {
    assert.equal((await worker.fetch(new Request(BASE + path), env, {})).status, 404);
  }
  assert.equal(calls.length, 0);
});

test('all successful API and error responses are noncacheable and no request metadata is echoed', async t => {
  const { env } = fixture(t);
  const response = await worker.fetch(post('/v1/appearance', report(), { 'CF-Connecting-IP': '203.0.113.9', 'User-Agent': '<svg onload=alert(1)>' }), env, {});
  const stats = await fetchStats(env);
  const error = await worker.fetch(post('/v1/appearance', { ...report(), extra: '<svg onload=alert(1)>' }), env, {});
  for (const result of [response, stats, error]) {
    assert.equal(result.headers.get('Cache-Control'), 'no-store');
    assert.equal(result.headers.get('X-Content-Type-Options'), 'nosniff');
    assert.equal(result.headers.get('Access-Control-Allow-Origin'), null);
    const body = await result.text();
    assert.ok(!body.includes('203.0.113.9') && !body.includes('<svg') && !body.includes(report().installation_id));
  }
});
