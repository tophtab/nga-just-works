import test from 'node:test';
import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { BASE, ID, OTHER_ID, TEST_SALT, accessContext, fixture, post, report } from './local-d1.mjs';

// The initial RED is an explicit missing-feature assertion, not an import error.
const { default: worker = {}, resetPruneState = () => {} } = await import('../src/index.mjs').catch(error => {
  if (error.code === 'ERR_MODULE_NOT_FOUND') return {};
  throw error;
});

test('valid appearance persists one HMAC-only row in real SQLite', async t => {
  assert.equal(typeof worker.fetch, 'function', 'Worker ES module must implement fetch');
  const { env, sqlite, calls } = fixture(t);
  const before = Date.now();
  const response = await worker.fetch(post('/v1/appearance', report()), env, {});
  assert.equal(response.status, 204);
  assert.equal(await response.text(), '');
  const rows = sqlite.prepare('SELECT * FROM installations').all();
  assert.equal(rows.length, 1);
  assert.deepEqual(Object.keys(rows[0]).sort(), ['appearance', 'auto_check_updates', 'auto_clear_cache', 'board_tabs', 'bottom_bar_style', 'daily_history', 'first_profile', 'first_seen', 'home_layout', 'id_hash', 'last_seen', 'navigation_style', 'opted_out', 'predictive_back', 'sequence', 'tablet_mode', 'tablet_split', 'ui_style', 'version_name']);
  assert.equal(rows[0].id_hash, createHmac('sha256', TEST_SALT).update(ID).digest('hex'));
  assert.equal(rows[0].appearance, 'classic');
  assert.equal(rows[0].sequence, 1);
  assert.equal(rows[0].opted_out, 0);
  assert.ok(rows[0].last_seen >= before && rows[0].last_seen <= Date.now());
  assert.ok(!JSON.stringify(rows).includes(ID));
  assert.equal(calls.length, 1);
  assert.equal(calls[0].method, 'run');
  assert.ok(!calls[0].sql.includes(ID));
  assert.ok(calls[0].sql.includes('?'));
  assert.equal(env.WRITE_LIMITER.calls.length, 1);
  assert.equal(env.INSTALL_LIMITER.calls.length, 1);
  assert.ok(!env.INSTALL_LIMITER.calls[0].key.includes(ID));
});

test('validates lowercase UUIDv4, safe sequence, appearance and exact schema before budgets or SQL', async t => {
  const { env, sqlite } = fixture(t);
  const invalid = [
    report(1, 'classic', ID.toUpperCase()),
    report(1, 'classic', ID.replace('-4ff4-', '-3ff4-')),
    report(1, 'classic', ID.replace('-8ce7-', '-7ce7-')),
    report(1, 'classic', '00000000-0000-0000-0000-000000000000'),
    report(1, 'classic', ID + '\n'),
    report(1, 'classic', `x'); DROP TABLE installations;--`),
    report(1, 'classic', 42),
    report(0), report(-1), report(1.25), report('2'), report(null),
    report(Number.MAX_SAFE_INTEGER + 1),
    report(1, 'CLASSIC'), report(1, '<script>alert(1)</script>'), report(1, null),
    { installation_id: ID, sequence: 1 },
    { ...report(), timestamp: 0 },
    { ...report(), id_hash: 'attacker' },
    { ...report(), opted_out: 0 },
    { ...report(), __extra__: true },
    { sequence: 1, appearance: 'classic' },
    { installation_id: ID, appearance: 'classic' },
    [], null, 'string', 42,
    JSON.parse('{"__proto__":{},"installation_id":"' + ID + '","sequence":1,"appearance":"classic"}'),
  ];
  for (const payload of invalid) {
    let response;
    await assert.doesNotReject(async () => { response = await worker.fetch(post('/v1/appearance', payload), env, {}); });
    assert.equal(response.status, 400, 'invalid payload: ' + JSON.stringify(payload));
    assert.ok(!(await response.text()).includes('DROP TABLE'));
  }
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
  assert.equal(env.INSTALL_LIMITER.calls.length, 0);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
  const max = await worker.fetch(post('/v1/appearance', report(Number.MAX_SAFE_INTEGER)), env, {});
  assert.equal(max.status, 204);
  assert.equal(sqlite.prepare('SELECT sequence FROM installations').get().sequence, Number.MAX_SAFE_INTEGER);
});

test('duplicate JSON fields, including escaped duplicate names, are rejected before budgets and SQL', async t => {
  const { env, calls } = fixture(t);
  const rawBodies = [
    '{"installation_id":"' + ID + '","sequence":1,"sequence":2,"appearance":"classic"}',
    '{"installation_id":"' + ID + '","sequence":1,"appearance":"classic","appearance":"miuix"}',
    '{"installation_id":"' + ID + '","sequence":1,"appear\\u0061nce":"classic","appearance":"miuix"}',
    '{"installation_id":"' + ID + '","sequence":{"nested":1},"sequence":2,"appearance":"classic"}',
  ];
  for (const body of rawBodies) {
    const request = new Request(BASE + '/v1/appearance', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body });
    assert.equal((await worker.fetch(request, env, {})).status, 400);
  }
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
});

test('content type is JSON UTF-8 only and encoded bodies are rejected without SQL', async t => {
  const { env, calls } = fixture(t);
  for (const contentType of ['text/plain', 'application/jsonp', 'application/json; charset=gbk', 'application/json; boundary=x', '']) {
    const response = await worker.fetch(post('/v1/appearance', report(), { 'Content-Type': contentType }), env, {});
    assert.equal(response.status, 415, contentType);
  }
  assert.equal((await worker.fetch(post('/v1/appearance', report(), { 'Content-Encoding': 'gzip' }), env, {})).status, 415);
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
  assert.equal((await worker.fetch(post('/v1/appearance', report(), { 'Content-Type': 'Application/JSON; charset="utf-8"' }), env, {})).status, 204);
});

test('body limit counts streamed UTF-8 bytes including lying Content-Length and accepts exactly 512', async t => {
  const { env, calls } = fixture(t);
  const body = JSON.stringify(report());
  const raw = (content, headers = {}) => new Request(BASE + '/v1/appearance', {
    method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, body: content, duplex: 'half',
  });
  assert.equal((await worker.fetch(raw(body.padEnd(513)), env, {})).status, 413);
  assert.equal((await worker.fetch(raw(body.padEnd(513), { 'Content-Length': '1' }), env, {})).status, 413);
  assert.equal((await worker.fetch(raw(body, { 'Content-Length': '513' }), env, {})).status, 413);
  assert.equal((await worker.fetch(raw(body, { 'Content-Length': 'invalid' }), env, {})).status, 400);
  assert.equal((await worker.fetch(raw(' '.repeat(200) + '中'.repeat(105)), env, {})).status, 413);
  let cancelled = false;
  const stream = new ReadableStream({
    start(controller) { controller.enqueue(new TextEncoder().encode(body)); controller.enqueue(new Uint8Array(513)); },
    cancel() { cancelled = true; },
  });
  assert.equal((await worker.fetch(raw(stream), env, {})).status, 413);
  assert.equal(cancelled, true);
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
  assert.equal((await worker.fetch(raw(body.padEnd(512)), env, {})).status, 204);
});

test('malformed JSON and invalid UTF-8 return 400 rather than throwing', async t => {
  const { env, calls } = fixture(t);
  for (const body of ['', '{', 'null', '{"appearance": NaN}', new Uint8Array([0xff])]) {
    const request = new Request(BASE + '/v1/appearance', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body });
    let response;
    await assert.doesNotReject(async () => { response = await worker.fetch(request, env, {}); });
    assert.equal(response.status, 400);
  }
  assert.equal(calls.length, 0);
});

function unknownStats(now, total, classic, miuix, expressive = 0, newToday = 0) {
  const unknown = { key: null, count: total };
  const buckets = keys => [...keys.map(key => ({ key, count: 0 })), { ...unknown }];
  const dates = Array.from({ length: 30 }, (_, index) => new Date(now + 8 * 3600000 - (29 - index) * 86400000).toISOString().slice(0, 10));
  const distributions = {
    versions: [{ ...unknown }], bottom_bar: buckets(['classic', 'floating', 'os4', 'liquid', 'not_applicable']),
    tablet_mode: buckets(['phone', 'tablet']), tablet_split: buckets(['enabled', 'disabled', 'not_applicable']),
    home_layout: buckets(['fill', 'compact', 'not_applicable']),
    predictive_back: buckets(['enabled', 'disabled']), auto_clear_cache: buckets(['0', '50', '100', '200']),
    board_tabs: buckets(['enabled', 'disabled']), auto_check_updates: buckets(['enabled', 'disabled']),
  };
  return { window_days: 30, as_of: new Date(now).toISOString(), total, classic, expressive, miuix, ...distributions,
    daily_new_install_window_days: 30, daily_new_installs: dates.map((date, index) => ({ date, count: index === dates.length - 1 ? newToday : 0 })) };
}

async function legacyStats(env, ctx = accessContext()) {
  const { cohorts, ...data } = await stats(env, ctx);
  const { window_days, as_of, daily_new_install_window_days, daily_new_installs, ...stock } = data;
  assert.deepEqual(cohorts.stock, stock);
  assert.ok(Number.isSafeInteger(cohorts.new.total));
  assert.equal(cohorts.new.total, daily_new_installs.reduce((sum, day) => sum + day.count, 0));
  return data;
}

async function stats(env, ctx = accessContext()) {
  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx);
  assert.equal(response.status, 200);
  return response.json();
}

test('sequence retries and older messages do not refresh last_seen or overwrite appearance', async t => {
  const { env, sqlite } = fixture(t);
  let now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  assert.equal((await worker.fetch(post('/v1/appearance', report(5)), env, {})).status, 204);
  const first = { ...sqlite.prepare('SELECT * FROM installations').get() };
  now += 100_000;
  for (const sequence of [5, 4, 1]) {
    assert.equal((await worker.fetch(post('/v1/appearance', report(sequence, 'miuix')), env, {})).status, 204);
    assert.deepEqual({ ...sqlite.prepare('SELECT * FROM installations').get() }, first);
  }
  now += 100_000;
  assert.equal((await worker.fetch(post('/v1/appearance', report(6, 'miuix')), env, {})).status, 204);
  const current = sqlite.prepare('SELECT * FROM installations').get();
  assert.equal(current.appearance, 'miuix');
  assert.equal(current.last_seen, now);
  assert.equal(current.sequence, 6);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
});

test('authenticated stats aggregate unique switches and return exactly counts with server ISO time', async t => {
  const { env, calls, batchCalls } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  assert.deepEqual(await legacyStats(env), unknownStats(now, 0, 0, 0));
  await worker.fetch(post('/v1/appearance', report(1)), env, {});
  assert.deepEqual(await legacyStats(env), unknownStats(now, 1, 1, 0, 0, 1));
  await worker.fetch(post('/v1/appearance', report(2, 'miuix')), env, {});
  await worker.fetch(post('/v1/appearance', report(1, 'classic', OTHER_ID)), env, {});
  assert.deepEqual(await legacyStats(env), unknownStats(now, 2, 1, 1, 0, 2));
  const reads = calls.filter(call => call.method === 'all');
  assert.equal(reads.length, 9);
  assert.equal(batchCalls.length, 3);
  assert.ok(batchCalls.every(batch => batch.count === 3));
  for (let index = 0; index < batchCalls.length; index++) {
    const summary = reads.find(call => call.sql === batchCalls[index].sql[0]);
    const firstProfiles = reads.find(call => call.sql === batchCalls[index].sql[1]);
    const newInstalls = reads.find(call => call.sql === batchCalls[index].sql[2]);
    assert.ok(summary && firstProfiles && newInstalls);
    assert.match(firstProfiles.sql, /GROUP BY day, first_profile/i);
    assert.ok(!/id_hash|SELECT \*|LIMIT/i.test(firstProfiles.sql));
    assert.match(summary.sql, /GROUP BY/i);
    assert.match(summary.sql, /COUNT\s*\(/i);
    assert.match(summary.sql, /COALESCE\(ui_style, appearance\)/i);
    assert.ok(!/id_hash|SELECT \*|LIMIT/i.test(summary.sql));
    assert.deepEqual(summary.values, [now - 30 * 24 * 60 * 60 * 1000]);
    assert.match(newInstalls.sql, /first_seen/i);
    assert.ok(!/id_hash|SELECT \*|LIMIT/i.test(newInstalls.sql));
  }
});

test('admin API requires runtime Access and forged client headers never authenticate', async t => {
  const { env, calls } = fixture(t);
  const forged = {
    'Cf-Access-Jwt-Assertion': 'forged.jwt.value',
    'Cf-Access-Authenticated-User-Email': 'owner@example.test',
    'Authorization': 'Bearer shared-client-key',
    'Cookie': 'CF_Authorization=forged',
  };
  for (const ctx of [undefined, {}, { access: null }, { access: false }]) {
    const response = await worker.fetch(new Request(BASE + '/admin/api/stats', { headers: forged }), env, ctx);
    assert.equal(response.status, 403);
    assert.ok(!(await response.text()).includes('owner@example.test'));
  }
  assert.equal(calls.length, 0);
  assert.equal((await worker.fetch(new Request(BASE + '/admin/api/stats'), env, accessContext())).status, 200);
});

test('higher opt-out immediately removes a count and older reports cannot resurrect its tombstone', async t => {
  const { env, sqlite } = fixture(t);
  let now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  await worker.fetch(post('/v1/appearance', report(10, 'miuix')), env, {});
  now += 1000;
  const response = await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 11 }), env, {});
  assert.equal(response.status, 204);
  assert.equal(await response.text(), '');
  assert.equal((await stats(env)).total, 0);
  const tombstone = { ...sqlite.prepare('SELECT * FROM installations').get() };
  assert.equal(tombstone.appearance, null);
  assert.equal(tombstone.opted_out, 1);
  assert.equal(tombstone.sequence, 11);
  assert.equal(tombstone.last_seen, now);
  now += 1000;
  for (const sequence of [11, 10, 1]) {
    assert.equal((await worker.fetch(post('/v1/appearance', report(sequence)), env, {})).status, 204);
    assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence }), env, {})).status, 204);
    assert.deepEqual({ ...sqlite.prepare('SELECT * FROM installations').get() }, tombstone);
    assert.equal((await stats(env)).total, 0);
  }
});

test('re-opt-in uses the same HMAC row with higher sequence and late opt-out cannot override it', async t => {
  const { env, sqlite } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  // Withdraw before a delayed first report: the tombstone still blocks it.
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 2 }), env, {})).status, 204);
  assert.equal((await worker.fetch(post('/v1/appearance', report(1)), env, {})).status, 204);
  assert.equal((await stats(env)).total, 0);
  assert.equal((await worker.fetch(post('/v1/appearance', report(3, 'miuix')), env, {})).status, 204);
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 2 }), env, {})).status, 204);
  assert.deepEqual(await legacyStats(env), unknownStats(now, 1, 0, 1));
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
  const row = sqlite.prepare('SELECT * FROM installations').get();
  assert.equal(row.opted_out, 0);
  assert.equal(row.sequence, 3);
  assert.equal(row.id_hash, createHmac('sha256', TEST_SALT).update(ID).digest('hex'));
});

test('opt-out has its own strict two-field schema and rejects report fields before any budget', async t => {
  const { env, calls } = fixture(t);
  for (const payload of [report(), { installation_id: ID }, { installation_id: ID, sequence: 0 }, { installation_id: ID.toUpperCase(), sequence: 1 }, { installation_id: ID, sequence: 1, extra: null }]) {
    assert.equal((await worker.fetch(post('/v1/opt-out', payload), env, {})).status, 400);
  }
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
});

test('Access aud-only and service-token contexts work without calling or exposing identity', async t => {
  const { env } = fixture(t);
  for (const access of [
    { aud: 'local-warp-or-service-token' },
    { aud: 'local-browser', getIdentity() { throw new Error('must not read identity'); } },
  ]) {
    const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, { access });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).total, 0);
  }
});

test('stats exclude expired server last_seen even before cron; exact 30-day boundary remains', async t => {
  resetPruneState();
  const { env, sqlite } = fixture(t);
  const now = 1_800_000_000_000;
  const cutoff = now - 30 * 24 * 60 * 60 * 1000;
  t.mock.method(Date, 'now', () => now);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)');
  insert.run('a'.repeat(64), 'classic', 1, cutoff - 1, 0);
  insert.run('b'.repeat(64), 'miuix', 1, cutoff, 0);
  insert.run('c'.repeat(64), 'classic', 1, now, 0);
  insert.run('d'.repeat(64), null, 1, now, 1);
  const ctx = accessContext();
  assert.deepEqual(await legacyStats(env, ctx), unknownStats(now, 2, 1, 1, 0, 0));
  // Expired physical rows are pruned in the background on this first dashboard read,
  // while the aggregate independently enforces the strict 30-day cutoff.
  await ctx.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 3);
});

test('scheduled cleanup removes expired active rows and tombstones only using server time', async t => {
  assert.equal(typeof worker.scheduled, 'function', 'Worker must implement the daily scheduled cleanup');
  const { env, sqlite, calls } = fixture(t);
  const now = 1_800_000_000_000;
  const cutoff = now - 30 * 24 * 60 * 60 * 1000;
  t.mock.method(Date, 'now', () => now);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)');
  insert.run('a'.repeat(64), 'classic', 1, cutoff - 1, 0);
  insert.run('b'.repeat(64), null, 1, cutoff - 1, 1);
  insert.run('c'.repeat(64), 'miuix', 1, cutoff, 0);
  insert.run('d'.repeat(64), null, 1, cutoff, 1);
  await worker.scheduled({ scheduledTime: 0, cron: '0 3 * * *' }, env, {});
  assert.deepEqual(sqlite.prepare('SELECT id_hash FROM installations ORDER BY id_hash').all().map(row => row.id_hash), ['c'.repeat(64), 'd'.repeat(64)]);
  assert.equal(calls.filter(call => call.method === 'run').length, 2);
  assert.equal(calls.find(call => call.method === 'run' && /^DELETE/i.test(call.sql)).method, 'run');
  assert.ok(calls.some(call => /UPDATE installations SET daily_history/i.test(call.sql)));
  const deletion = calls.find(call => /^DELETE FROM installations/i.test(call.sql));
  assert.match(deletion.sql, /^DELETE FROM installations WHERE last_seen < \?/i);
  assert.deepEqual(deletion.values, [cutoff]);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
  assert.equal(env.INSTALL_LIMITER.calls.length, 0);
  await worker.scheduled({}, env, {});
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
});
