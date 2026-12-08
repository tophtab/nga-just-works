import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import worker from '../src/index.mjs';
import { BASE, ID, OTHER_ID, accessContext, fixture, post, report } from './local-d1.mjs';

const migration = readFileSync(new URL('../migrations/0001_appearance.sql', import.meta.url), 'utf8');

test('migration is repeatable and enforces real SQLite single-row state constraints', t => {
  const { sqlite } = fixture(t);
  assert.doesNotThrow(() => sqlite.exec(migration));
  const columns = sqlite.prepare('PRAGMA table_info(installations)').all();
  assert.deepEqual(columns.map(row => row.name), ['id_hash', 'appearance', 'sequence', 'last_seen', 'opted_out', 'version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout']);
  assert.equal(columns.find(row => row.name === 'id_hash').pk, 1);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)');
  const hash = 'a'.repeat(64);
  insert.run(hash, 'classic', 1, 1_800_000_000_000, 0);
  assert.throws(() => insert.run(hash, 'miuix', 2, 1_800_000_000_000, 0), /UNIQUE/);
  for (const values of [
    ['A'.repeat(64), 'classic', 1, 100, 0],
    ['z'.repeat(64), 'classic', 1, 100, 0],
    ['b'.repeat(63), 'classic', 1, 100, 0],
    ['b'.repeat(64), null, 1, 100, 0],
    ['b'.repeat(64), 'miuix', 1, 100, 1],
    ['b'.repeat(64), 'other', 1, 100, 0],
    ['b'.repeat(64), 'classic', 0, 100, 0],
    ['b'.repeat(64), 'classic', 1.2, 100, 0],
    ['b'.repeat(64), 'classic', Number.MAX_SAFE_INTEGER + 1, 100, 0],
    ['b'.repeat(64), 'classic', 1, -1, 0],
    ['b'.repeat(64), 'classic', 1, 1.5, 0],
    ['b'.repeat(64), 'classic', 1, 100, 2],
  ]) assert.throws(() => insert.run(...values), /CHECK/);
  insert.run('c'.repeat(64), null, 1, 100, 1);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
  assert.ok(sqlite.prepare('PRAGMA index_list(installations)').all().some(row => row.name === 'installations_last_seen'));
});

test('SQL injection strings never reach D1; valid values only enter prepared bind arguments', async t => {
  const { env, calls, sqlite } = fixture(t);
  const attacks = [
    { ...report(), installation_id: "' OR 1=1; DROP TABLE installations; --" },
    { ...report(), appearance: "classic'); DELETE FROM installations; --" },
    { ...report(), sequence: '1 OR 1=1' },
  ];
  for (const payload of attacks) {
    assert.equal((await worker.fetch(post('/v1/appearance', payload), env, {})).status, 400);
  }
  assert.equal(calls.length, 0);
  assert.equal((await worker.fetch(post('/v1/appearance', report()), env, {})).status, 204);
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: OTHER_ID, sequence: 2 }), env, {})).status, 204);
  const result = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, accessContext());
  assert.equal(result.status, 200);
  assert.deepEqual({ ...sqlite.prepare('SELECT appearance, sequence, opted_out FROM installations WHERE opted_out = 0').get() }, { appearance: 'classic', sequence: 1, opted_out: 0 });
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
  for (const call of calls) {
    assert.ok(call.sql.includes('?'));
    assert.ok(!call.sql.includes(ID) && !call.sql.includes(OTHER_ID));
    assert.ok(!call.values.includes(ID) && !call.values.includes(OTHER_ID));
    if (call.method === 'run' && /^INSERT/i.test(call.sql.trim())) {
      assert.equal((call.sql.match(/\?/g) ?? []).length, 10);
      assert.equal(call.values.length, 10);
      assert.deepEqual(call.values.slice(5), [null, null, null, null, null]);
      assert.match(call.values[0], /^[0-9a-f]{64}$/);
    } else if (call.method === 'run') {
      assert.match(call.sql, /^DELETE FROM installations WHERE last_seen < \?/);
      assert.equal(call.values.length, 1);
      assert.ok(Number.isSafeInteger(call.values[0]));
    }
  }
});

test('concurrently delayed messages converge to highest sequence with one unique appearance count', async t => {
  const { env, sqlite } = fixture(t);
  const sequences = [12, 6, 9, 2, 8, 12, 3, 11, 5, 4, 10, 1, 7];
  const responses = await Promise.all(sequences.map(sequence => worker.fetch(post('/v1/appearance', report(sequence, sequence === 12 ? 'miuix' : 'classic')), env, {})));
  assert.ok(responses.every(response => response.status === 204));
  const row = sqlite.prepare('SELECT * FROM installations').get();
  assert.equal(row.sequence, 12);
  assert.equal(row.appearance, 'miuix');
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, accessContext());
  const stats = await response.json();
  assert.equal(stats.total, 1);
  assert.equal(stats.classic, 0);
  assert.equal(stats.miuix, 1);
});

test('stream failures return generic 400 without budgets or D1 and invalid bodies win over missing config', async t => {
  const { env, calls } = fixture(t);
  const request = new Request(BASE + '/v1/appearance', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, duplex: 'half',
    body: new ReadableStream({ start(controller) { controller.error(new Error('private transport error')); } }),
  });
  const response = await worker.fetch(request, env, {});
  assert.equal(response.status, 400);
  assert.ok(!(await response.text()).includes('transport'));
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
  assert.equal(calls.length, 0);
  assert.equal((await worker.fetch(post('/v1/appearance', { ...report(), extra: 1 }), {}, {})).status, 400);
});
