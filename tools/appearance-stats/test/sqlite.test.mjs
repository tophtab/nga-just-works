import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import worker, { resetPruneState } from '../src/index.mjs';
import { BASE, ID, OTHER_ID, accessContext, fixture, post, report } from './local-d1.mjs';

const migration = readFileSync(new URL('../migrations/0001_appearance.sql', import.meta.url), 'utf8');

test('migration is repeatable and enforces real SQLite single-row state constraints', t => {
  const { sqlite } = fixture(t);
  assert.doesNotThrow(() => sqlite.exec(migration));
  const columns = sqlite.prepare('PRAGMA table_info(installations)').all();
  assert.deepEqual(columns.map(row => row.name), ['id_hash', 'appearance', 'sequence', 'last_seen', 'opted_out', 'version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout', 'predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates', 'daily_history', 'ui_style', 'first_seen', 'first_profile', 'navigation_style']);
  assert.equal(columns.find(row => row.name === 'id_hash').pk, 1);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)');
  const hash = 'a'.repeat(64);
  insert.run(hash, 'classic', 1, 1_800_000_000_000, 0);
  assert.equal(sqlite.prepare('SELECT first_seen FROM installations WHERE id_hash = ?').get(hash).first_seen, 0);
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
  assert.throws(() => insert.run('e'.repeat(64), 'expressive', 1, 100, 0), /CHECK/);
  const extended = sqlite.prepare('PRAGMA table_info(installations)').all();
  assert.equal(extended.find(row => row.name === 'ui_style').notnull, 0);
  assert.equal(extended.find(row => row.name === 'first_seen').notnull, 1);
  assert.equal(extended.find(row => row.name === 'first_seen').dflt_value, '0');
  insert.run('c'.repeat(64), null, 1, 100, 1);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
  assert.ok(sqlite.prepare('PRAGMA index_list(installations)').all().some(row => row.name === 'installations_last_seen'));
  const old = sqlite.prepare('SELECT * FROM installations WHERE id_hash = ?').get('a'.repeat(64));
  assert.equal(old.first_seen, 0);
  assert.equal(old.first_profile, null);
  assert.equal(old.navigation_style, null);
  assert.equal(old.ui_style, null);
  assert.equal(old.appearance, 'classic');
  assert.throws(() => sqlite.prepare("UPDATE installations SET ui_style = 'unknown'").run(), /CHECK/);
  assert.throws(() => sqlite.prepare('UPDATE installations SET first_seen = -1').run(), /CHECK/);
  assert.throws(() => sqlite.prepare("UPDATE installations SET bottom_bar_style = 'liquid'").run(), /CHECK/);
  assert.throws(() => sqlite.prepare("UPDATE installations SET navigation_style = 'unknown'").run(), /CHECK/);
  for (const profile of ['{', '{}', '[null]', JSON.stringify(Array(10).fill(null))]) {
    assert.throws(() => sqlite.prepare('UPDATE installations SET first_profile = ?').run(profile), /CHECK/);
  }
});

test('SQL injection strings never reach D1; valid values only enter prepared bind arguments', async t => {
  resetPruneState();
  const { env, calls, sqlite } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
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
  const ctx = accessContext();
  const result = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx);
  assert.equal(result.status, 200);
  await ctx.flush();
  assert.deepEqual({ ...sqlite.prepare('SELECT appearance, sequence, opted_out FROM installations WHERE opted_out = 0').get() }, { appearance: 'classic', sequence: 1, opted_out: 0 });
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
  for (const call of calls) {
    assert.ok(call.sql.includes('?'));
    assert.ok(!call.sql.includes(ID) && !call.sql.includes(OTHER_ID));
    assert.ok(!call.values.includes(ID) && !call.values.includes(OTHER_ID));
    if (call.method === 'run' && /^INSERT/i.test(call.sql.trim())) {
      assert.equal((call.sql.match(/\?/g) ?? []).length, 22);
      assert.equal(call.values.length, 22);
      assert.deepEqual(call.values.slice(5, 14), [null, null, null, null, null, null, null, null, null]);
      const today = new Date(now + 8 * 3600000).toISOString().slice(0, 10);
      const expectedHistory = call.values[4] ? '{}' : JSON.stringify({ [today]: ['classic', null, null, null, null, null, null, null, null, null] });
      assert.equal(call.values[14], expectedHistory);
      assert.ok(call.values[15] === null || call.values[15] === 'classic');
      assert.equal(call.values[16], call.values[4] ? 0 : now);
      assert.equal(call.values[17], null);
      assert.deepEqual(call.values[18] === null ? null : JSON.parse(call.values[18]),
        call.values[4] ? null : ['classic', ...Array(9).fill(null)]);
      const oldestDay = new Date(now - 29 * 86400000 + 8 * 3600000).toISOString().slice(0, 10);
      assert.deepEqual(call.values.slice(19), [Date.parse(oldestDay + 'T00:00:00+08:00'), oldestDay, today]);
      assert.match(call.values[0], /^[0-9a-f]{64}$/);
    } else if (call.method === 'run' && /^DELETE FROM installations/i.test(call.sql)) {
      assert.match(call.sql, /^DELETE FROM installations WHERE last_seen < \?/);
      assert.deepEqual(call.values, [now - 30 * 24 * 60 * 60 * 1000]);
    } else if (call.method === 'run') {
      assert.match(call.sql, /UPDATE installations SET daily_history/i);
      const oldestDay = new Date(now - 29 * 86400000 + 8 * 3600000).toISOString().slice(0, 10);
      const midnight = Date.parse(oldestDay + 'T00:00:00+08:00');
      assert.deepEqual(call.values, [oldestDay, midnight, oldestDay, midnight]);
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
