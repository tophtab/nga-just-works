import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { resetPruneState } from '../src/index.mjs';
import { BASE, ID, OTHER_ID, accessContext, fixture, post, report } from './local-d1.mjs';

const names = ['versions', 'bottom_bar', 'tablet_mode', 'tablet_split', 'home_layout', 'predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates'];
const bucket = (key, count = 0) => ({ key, count });
const defaults = {
  versions: [bucket(null)],
  bottom_bar: ['classic', 'floating', 'os4', 'liquid', 'not_applicable', null].map(key => bucket(key)),
  tablet_mode: ['phone', 'tablet', null].map(key => bucket(key)),
  tablet_split: ['enabled', 'disabled', 'not_applicable', null].map(key => bucket(key)),
  home_layout: ['fill', 'compact', 'not_applicable', null].map(key => bucket(key)),
  predictive_back: ['enabled', 'disabled', null].map(key => bucket(key)),
  auto_clear_cache: ['0', '50', '100', '200', null].map(key => bucket(key)),
  board_tabs: ['enabled', 'disabled', null].map(key => bucket(key)),
  auto_check_updates: ['enabled', 'disabled', null].map(key => bucket(key)),
};
const details = (changes = {}) => ({ version: '8.0', bottom_bar: 'floating', tablet_mode: 'phone', tablet_split: 'not_applicable', home_layout: 'not_applicable', predictive_back: 'enabled', auto_clear_cache: '100', board_tabs: 'enabled', auto_check_updates: 'disabled', ...changes });
const v2 = (sequence = 1, changes = {}, appearance = 'miuix', installation_id = ID) => ({ ...report(sequence, appearance, installation_id), details: details(changes) });
const requestStats = (env, ctx = accessContext()) => worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx);
async function stats(env, ctx = accessContext()) { const response = await requestStats(env, ctx); assert.equal(response.status, 200); return response.json(); }
function totals(data) {
  assert.equal(data.total, data.classic + data.expressive + data.miuix);
  for (const name of names) {
    assert.ok(Array.isArray(data[name]), name + ' distribution must exist');
    assert.equal(data[name].reduce((sum, row) => sum + row.count, 0), data.total, name);
  }
}
const get = (data, name, key) => data[name].find(row => row.key === key)?.count;
const group = (changes = {}) => ({ appearance: 'classic', version_name: null, bottom_bar_style: null, tablet_mode: null, tablet_split: null, home_layout: null, predictive_back: null, auto_clear_cache: null, board_tabs: null, auto_check_updates: null, count: 1, total: 1, groups: 1, ...changes });
function fakeDB(result) {
  return { prepare() { return { bind() { return this; }, async run() { return { success: true }; } }; },
    async batch(statements) { return statements.map((_, index) => index === 0 ? result : { success: true, results: [] }); } };
}

test('empty database returns all nine complete zero distributions in both views', async t => {
  const { env } = fixture(t); const data = await stats(env);
  for (const name of names) {
    assert.deepEqual(data[name], defaults[name]);
    assert.deepEqual(data.cohorts.stock[name], defaults[name]);
    assert.deepEqual(data.cohorts.new[name], defaults[name]);
  }
  assert.deepEqual(Object.keys(data).sort(), ['window_days', 'as_of', 'total', 'classic', 'expressive', 'miuix', ...names, 'cohorts', 'daily_new_install_window_days', 'daily_new_installs'].sort());
  assert.equal(data.cohorts.new.appearance_unknown, 0);
  assert.equal(data.daily_new_install_window_days, 30);
  assert.equal(data.daily_new_installs.length, 30);
  assert.ok(data.daily_new_installs.every(row => Number.isSafeInteger(row.count) && row.count === 0));
  totals(data);
});

test('mixed v1/v2 groups count unknown and not-applicable separately and preserve exact version strings', async t => {
  const { env, sqlite } = fixture(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  await worker.fetch(post('/v1/appearance', v2(1, { version: 'unknown' }, 'miuix', OTHER_ID)), env, {});
  await worker.fetch(post('/v1/appearance', v2(1, { version: '__proto__', bottom_bar: 'not_applicable', tablet_mode: 'tablet', tablet_split: 'disabled', home_layout: 'compact' }, 'classic', '00000000-0000-4000-8000-000000000001')), env, {});
  await worker.fetch(post('/v1/appearance', v2(1, { version: '8.0', bottom_bar: 'os4', tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'fill' }, 'miuix', '00000000-0000-4000-8000-000000000002')), env, {});
  await worker.fetch(post('/v1/appearance', v2(1, { version: '8.0', bottom_bar: 'classic' }, 'miuix', '00000000-0000-4000-8000-000000000003')), env, {});
  const data = await stats(env);
  assert.equal(data.total, 5); assert.equal(data.classic, 2); assert.equal(data.expressive, 0); assert.equal(data.miuix, 3); totals(data);
  assert.deepEqual(data.versions, [bucket('8.0', 2), bucket('__proto__', 1), bucket('unknown', 1), bucket(null, 1)]);
  assert.deepEqual(data.bottom_bar, ['classic', 'floating', 'os4', 'liquid', 'not_applicable', null].map(key => bucket(key, key === 'liquid' ? 0 : 1)));
  assert.deepEqual(data.tablet_mode, [bucket('phone', 2), bucket('tablet', 2), bucket(null, 1)]);
  assert.deepEqual(data.tablet_split, [bucket('enabled', 1), bucket('disabled', 1), bucket('not_applicable', 2), bucket(null, 1)]);
  assert.deepEqual(data.home_layout, [bucket('fill', 1), bucket('compact', 1), bucket('not_applicable', 2), bucket(null, 1)]);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 5);
});

test('profile-only changes move distributions without growing total and delayed profiles cannot move them back', async t => {
  const { env } = fixture(t);
  await worker.fetch(post('/v1/appearance', v2()), env, {});
  await worker.fetch(post('/v1/appearance', v2(2, { version: '9+rc', bottom_bar: 'os4', tablet_mode: 'tablet', tablet_split: 'disabled', home_layout: 'compact' })), env, {});
  for (const sequence of [2, 1]) await worker.fetch(post('/v1/appearance', v2(sequence)), env, {});
  const data = await stats(env); totals(data); assert.equal(data.total, 1);
  assert.deepEqual(data.versions, [bucket('9+rc', 1), bucket(null)]);
  assert.equal(get(data, 'bottom_bar', 'os4'), 1); assert.equal(get(data, 'tablet_split', 'disabled'), 1);
  await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 3 }), env, {});
  const empty = await stats(env); totals(empty); assert.equal(empty.total, 0);
  for (const name of names) assert.deepEqual(empty[name], defaults[name]);
});

test('all distributions keep exact 30-day cutoff and exclude retained tombstones and expired legacy rows', async t => {
  resetPruneState();
  const { env, sqlite } = fixture(t);
  const now = 1_800_000_000_000; const cutoff = now - 30 * 24 * 60 * 60 * 1000;
  t.mock.method(Date, 'now', () => now);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)');
  insert.run('a'.repeat(64), 'classic', 1, cutoff - 1, 0);
  insert.run('b'.repeat(64), 'classic', 1, cutoff, 0);
  insert.run('c'.repeat(64), null, 1, cutoff, 1);
  insert.run('d'.repeat(64), null, 1, cutoff - 1, 1);
  await worker.fetch(post('/v1/appearance', v2()), env, {});
  const ctx = accessContext();
  const data = await stats(env, ctx); totals(data); assert.equal(data.total, 2);
  for (const name of names) assert.equal(get(data, name, null), 1);
  await ctx.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 3);
});

test('one transactional D1 batch supplies all ten current groups and new-install counts without identity or LIMIT', async t => {
  const { env, calls, batchCalls } = fixture(t);
  await worker.fetch(post('/v1/appearance', v2()), env, {});
  const data = await stats(env); assert.ok(data.versions);
  const reads = calls.filter(call => call.method !== 'run');
  assert.equal(reads.length, 3); assert.ok(reads.every(read => read.method === 'all'));
  assert.equal(batchCalls.length, 1); assert.equal(batchCalls[0].count, 3);
  const summary = reads.find(read => /GROUP BY/i.test(read.sql));
  for (const key of ['appearance', 'ui_style', 'version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout', 'predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates']) assert.ok(summary.sql.includes(key));
  assert.match(summary.sql, /GROUP BY/i); assert.match(summary.sql, /COUNT\s*\(/i);
  assert.ok(reads.every(read => !/id_hash|SELECT \*|LIMIT/i.test(read.sql)));
  assert.equal(summary.values.length, 1);
  const [, firstProfiles, newInstalls] = reads;
  assert.match(firstProfiles.sql, /GROUP BY day, first_profile/i);
  assert.match(newInstalls.sql, /first_seen/i);
  assert.match(newInstalls.sql, /GROUP BY day/i);
  assert.deepEqual(firstProfiles.values, newInstalls.values);
});

test('a write after the transactional D1 batch cannot mix old summary with newer style groups', async t => {
  const { env, db, sqlite, batchCalls } = fixture(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  let changed = false;
  env.DB = { prepare: sql => db.prepare(sql), async batch(statements) {
    const snapshot = await db.batch(statements);
    if (!changed) { changed = true; await worker.fetch(post('/v1/appearance', v2(2)), env, {}); }
    return snapshot;
  } };
  const data = await stats(env);
  assert.equal(changed, true); assert.equal(batchCalls.length, 1); totals(data);
  assert.equal(data.classic, 1); assert.equal(data.miuix, 0); assert.equal(data.expressive, 0); assert.deepEqual(data.versions, [bucket(null, 1)]);
  assert.equal(sqlite.prepare('SELECT appearance FROM installations').get().appearance, 'miuix');
});

test('group counts, snapshot totals and completeness are validated as positive safe integers before API output', async t => {
  const { env } = fixture(t);
  const bad = [
    [null], [{}], [group({ count: 0 })], [group({ count: -1 })], [group({ count: 1.5 })], [group({ count: '1' })],
    [group({ count: Number.MAX_SAFE_INTEGER + 1 })], [group({ total: 2 })], [group({ groups: 2 })],
    [group({ appearance: 'unknown' })],
    [group({ count: Number.MAX_SAFE_INTEGER, total: Number.MAX_SAFE_INTEGER, groups: 2 }), group({ appearance: 'miuix', count: 1, total: Number.MAX_SAFE_INTEGER, groups: 2 })],
    [group({ groups: 2, total: 2 }), group({ appearance: 'miuix', groups: 2, total: 3 })],
    [group({ groups: 2, total: 2 }), group({ groups: 2, total: 2 })],
  ];
  for (const rows of bad) {
    env.DB = fakeDB({ success: true, results: rows });
    const response = await requestStats(env); assert.equal(response.status, 503, JSON.stringify(rows));
    assert.deepEqual(await response.json(), { error: 'service_unavailable' });
  }
});

test('malformed D1 all result fails closed and private extra group fields never escape a valid result', async t => {
  const { env } = fixture(t);
  for (const result of [null, {}, { success: false, results: [] }, { success: 'true', results: [] }, { success: true }, { success: true, results: {} }]) {
    env.DB = fakeDB(result); assert.equal((await requestStats(env)).status, 503);
  }
  env.DB = fakeDB({ success: true, results: [group({ id_hash: 'private-row-detail', extra: 'private-value' })] });
  const response = await requestStats(env); assert.equal(response.status, 200);
  const text = await response.text(); assert.ok(!/id_hash|private|extra/.test(text));
  totals(JSON.parse(text));
});

test('partial or cross-invalid stored profiles fail closed instead of being silently recast as unknown', async t => {
  const { env, sqlite } = fixture(t);
  await worker.fetch(post('/v1/appearance', v2()), env, {});
  sqlite.exec('UPDATE installations SET version_name = NULL');
  assert.equal((await requestStats(env)).status, 503);
  sqlite.exec("UPDATE installations SET version_name = '8.0', tablet_mode = 'tablet'");
  assert.equal((await requestStats(env)).status, 503);
});

test('large version distribution is complete rather than a top-N sample', async t => {
  const { env, sqlite } = fixture(t);
  const insert = sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out, version_name, bottom_bar_style, tablet_mode, tablet_split, home_layout) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)');
  for (let i = 0; i < 600; i++) insert.run(i.toString(16).padStart(64, '0'), 'miuix', 1, Date.now(), 0, 'v' + i.toString().padStart(3, '0'), 'floating', 'phone', 'not_applicable', 'not_applicable');
  const data = await stats(env); totals(data);
  assert.equal(data.total, 600); assert.equal(data.versions.length, 601); assert.equal(get(data, 'versions', null), 0);
  assert.equal(get(data, 'versions', 'v000'), 1); assert.equal(get(data, 'versions', 'v599'), 1);
});


test('real SQLite snapshot truncation fails closed using its own window total and group count', async t => {
  const { env, db } = fixture(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  await worker.fetch(post('/v1/appearance', v2(1, {}, 'miuix', OTHER_ID)), env, {});
  env.DB = { prepare: sql => db.prepare(sql), async batch(statements) {
    const results = await db.batch(statements);
    return results.map((result, index) => index === 0 ? { ...result, results: result.results.slice(0, 1) } : result);
  } };
  const response = await requestStats(env);
  assert.equal(response.status, 503); assert.deepEqual(await response.json(), { error: 'service_unavailable' });
});

test('D1 grouped-read exceptions remain generic and do not fabricate a zero distribution', async t => {
  const { env } = fixture(t);
  env.DB = { prepare() { return { bind() { return this; }, async run() { return { success: true }; }, async all() { throw new Error('private version/id database detail'); } }; } };
  const response = await requestStats(env);
  assert.equal(response.status, 503); assert.deepEqual(await response.json(), { error: 'service_unavailable' });
});

test('local SQLite adapter all has D1 success/results fidelity and snapshot rows are detached', async t => {
  const { db, sqlite } = fixture(t);
  const query = db.prepare('SELECT appearance FROM installations WHERE sequence >= ?').bind(1);
  assert.equal(typeof query.all, 'function', 'adapter must expose D1 all');
  assert.deepEqual(await query.all(), { success: true, results: [] });
  sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)').run('a'.repeat(64), 'classic', 1, Date.now(), 0);
  const snapshot = await query.all();
  assert.deepEqual(snapshot, { success: true, results: [{ appearance: 'classic' }] });
  sqlite.exec("UPDATE installations SET appearance = 'miuix'");
  assert.equal(snapshot.results[0].appearance, 'classic');
});
