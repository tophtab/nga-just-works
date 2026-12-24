import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync, existsSync } from 'node:fs';
import worker from '../src/index.mjs';
import { BASE, ID, OTHER_ID, fixture, post, report } from './local-d1.mjs';

const columns = ['version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout', 'predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates'];
const details = (changes = {}) => ({ version: '7.0.0+local-1', bottom_bar: 'floating', tablet_mode: 'phone', tablet_split: 'not_applicable', home_layout: 'not_applicable', predictive_back: 'enabled', auto_clear_cache: '100', board_tabs: 'enabled', auto_check_updates: 'disabled', ...changes });
const v2 = (sequence = 1, changes = {}, appearance = 'miuix', installation_id = ID) => ({ ...report(sequence, appearance, installation_id), details: details(changes) });
const row = sqlite => ({ ...sqlite.prepare('SELECT * FROM installations').get() });
const profile = sqlite => columns.map(name => row(sqlite)[name]);

test('v2 profile-only higher sequence atomically replaces all nine dimensions on the same v1 installation', async t => {
  const { env, sqlite } = fixture(t);
  let now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  assert.equal((await worker.fetch(post('/v1/appearance', report()), env, {})).status, 204);
  const originalHash = row(sqlite).id_hash;
  now += 1000;
  assert.equal((await worker.fetch(post('/v1/appearance', v2(2)), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), ['7.0.0+local-1', 'floating', 'phone', 'not_applicable', 'not_applicable', 'enabled', '100', 'enabled', 'disabled']);
  now += 1000;
  assert.equal((await worker.fetch(post('/v1/appearance', v2(3, { version: '8.1', bottom_bar: 'os4', tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'compact' })), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), ['8.1', 'os4', 'tablet', 'enabled', 'compact', 'enabled', '100', 'enabled', 'disabled']);
  assert.equal(row(sqlite).id_hash, originalHash);
  assert.equal(row(sqlite).last_seen, now);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
});

test('legacy v1 writes store all nine dimensions as NULL without inferring defaults', async t => {
  const { env, sqlite } = fixture(t);
  assert.equal((await worker.fetch(post('/v1/appearance', report()), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), [null, null, null, null, null, null, null, null, null]);
});

test('expressive persists via ui_style while retaining the original classic appearance CHECK', async t => {
  const { env, sqlite } = fixture(t);
  const payload = { ...report(1, 'expressive'), details: details({ bottom_bar: 'not_applicable' }) };
  assert.equal((await worker.fetch(post('/v1/appearance', payload), env, {})).status, 204);
  const row = sqlite.prepare('SELECT appearance, ui_style, first_seen FROM installations').get();
  assert.deepEqual({ appearance: row.appearance, ui_style: row.ui_style }, { appearance: 'classic', ui_style: 'expressive' });
  assert.ok(row.first_seen > 0);
  assert.equal((await worker.fetch(post('/v1/appearance', { ...payload, sequence: 2 }), env, {})).status, 204);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, { access: { aud: 'local-test' } });
  const data = await response.json();
  assert.deepEqual([data.total, data.classic, data.expressive, data.miuix], [1, 0, 1, 0]);
});

test('details must be a complete exact five-or-nine-key object and cannot extend opt-out', async t => {
  const { env, calls } = fixture(t);
  const invalid = [null, [], 1, 'text', {}, { version: '1.0' }, { ...details(), extra: true }];
  for (const key of Object.keys(details())) {
    const partial = details(); delete partial[key]; invalid.push(partial);
  }
  for (const value of invalid) {
    assert.equal((await worker.fetch(post('/v1/appearance', { ...report(), details: value }), env, {})).status, 400);
  }
  for (const payload of [{ ...v2(), extra: true }, { ...report(), metadata: details() }]) {
    assert.equal((await worker.fetch(post('/v1/appearance', payload), env, {})).status, 400);
  }
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 1, details: details() }), env, {})).status, 400);
  assert.equal(calls.length, 0);
  assert.equal(env.WRITE_LIMITER.calls.length, 0);
});

test('version accepts ASCII 1..64 exact strings and rejects markup, Unicode, whitespace and controls', async t => {
  const { env, sqlite, calls } = fixture(t);
  for (const version of ['', 'a'.repeat(65), '版本1', 'a b', 'a/b', '<img src=x>', "1');--", '1\n', '1\r', '1\u0000', 42, null]) {
    const response = await worker.fetch(post('/v1/appearance', v2(1, { version })), env, {});
    assert.equal(response.status, 400, JSON.stringify(version));
    assert.deepEqual(await response.json(), { error: 'invalid_request' });
  }
  assert.equal(calls.length, 0);
  for (const [index, version] of ['A', 'a'.repeat(64), '0.1_RC-2+local', '__proto__', 'unknown'].entries()) {
    assert.equal((await worker.fetch(post('/v1/appearance', v2(index + 1, { version })), env, {})).status, 204);
    assert.equal(row(sqlite).version_name, version);
  }
});

test('appearance and phone/tablet cross-validation never invents an applicable default', async t => {
  const { env, calls, sqlite } = fixture(t);
  const invalid = [
    v2(1, { bottom_bar: 'not_applicable' }), v2(1, { bottom_bar: 'floating' }, 'classic'),
    v2(1, { bottom_bar: 'side' }), v2(1, { tablet_mode: 'auto' }),
    v2(1, { tablet_split: 'enabled' }), v2(1, { home_layout: 'fill' }),
    v2(1, { tablet_mode: 'tablet' }),
    v2(1, { tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'not_applicable' }),
    v2(1, { tablet_mode: 'tablet', tablet_split: 'not_applicable', home_layout: 'fill' }),
    v2(1, { tablet_mode: 'tablet', tablet_split: 'disabled', home_layout: 'wide' }),
  ];
  for (const payload of invalid) assert.equal((await worker.fetch(post('/v1/appearance', payload), env, {})).status, 400);
  assert.equal(calls.length, 0);
  const valid = [
    v2(1, { bottom_bar: 'not_applicable' }, 'classic'),
    v2(2, { bottom_bar: 'classic' }), v2(3, { bottom_bar: 'floating' }), v2(4, { bottom_bar: 'os4' }),
    v2(5, { tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'fill' }),
    v2(6, { tablet_mode: 'tablet', tablet_split: 'disabled', home_layout: 'compact' }),
    v2(7, { bottom_bar: 'not_applicable', tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'fill' }, 'classic'),
  ];
  for (const payload of valid) assert.equal((await worker.fetch(post('/v1/appearance', payload), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), ['7.0.0+local-1', 'not_applicable', 'tablet', 'enabled', 'fill', 'enabled', '100', 'enabled', 'disabled']);
});

test('duplicate nested or escaped details keys reject before budgets and SQLite', async t => {
  const { env, calls } = fixture(t);
  const body = JSON.stringify(v2());
  for (const raw of [body.replace('"version":', '"version":"duplicate","version":'), body.replace('"version":', '"ver\\u0073ion":"duplicate","version":'), body.replace('"details":', '"details":{},"details":')]) {
    const request = new Request(BASE + '/v1/appearance', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: raw });
    assert.equal((await worker.fetch(request, env, {})).status, 400);
  }
  assert.equal(calls.length, 0);
});

test('duplicate and late v2 profiles do not refresh time or overwrite any field', async t => {
  const { env, sqlite } = fixture(t);
  let now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  assert.equal((await worker.fetch(post('/v1/appearance', v2(5)), env, {})).status, 204);
  const original = row(sqlite);
  now += 1000;
  for (const sequence of [5, 4, 1]) {
    assert.equal((await worker.fetch(post('/v1/appearance', v2(sequence, { version: 'late', bottom_bar: 'os4' })), env, {})).status, 204);
    assert.deepEqual(row(sqlite), original);
  }
  assert.equal((await worker.fetch(post('/v1/appearance', report(6)), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), [null, null, null, null, null, null, null, null, null]);
  assert.equal(row(sqlite).sequence, 6);
  assert.equal(row(sqlite).last_seen, now);
});

test('opt-out clears all dimensions, blocks delayed profiles and handles unseen installs', async t => {
  const { env, sqlite } = fixture(t);
  assert.equal((await worker.fetch(post('/v1/appearance', v2(1)), env, {})).status, 204);
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 2 }), env, {})).status, 204);
  assert.deepEqual(profile(sqlite), [null, null, null, null, null, null, null, null, null]);
  const tombstone = row(sqlite);
  assert.equal((await worker.fetch(post('/v1/appearance', v2(2)), env, {})).status, 204);
  assert.deepEqual(row(sqlite), tombstone);
  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: OTHER_ID, sequence: 5 }), env, {})).status, 204);
  assert.equal((await worker.fetch(post('/v1/appearance', v2(4, {}, 'miuix', OTHER_ID)), env, {})).status, 204);
  assert.ok(sqlite.prepare('SELECT * FROM installations').all().every(record => record.opted_out === 1 && columns.every(key => record[key] === null)));
});


test('v2 max-length version fits unchanged 512-byte streaming cap and exact boundary is still enforced', async t => {
  const { env, calls } = fixture(t);
  const body = JSON.stringify(v2(1, { version: 'x'.repeat(64) }));
  assert.ok(Buffer.byteLength(body) < 512);
  const request = (text, headers = {}) => new Request(BASE + '/v1/appearance', { method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, body: text });
  assert.equal((await worker.fetch(request(body.padEnd(513), { 'Content-Length': '1' }), env, {})).status, 413);
  assert.equal(calls.length, 0);
  assert.equal((await worker.fetch(request(body.padEnd(512)), env, {})).status, 204);
});

test('concurrent legacy and v2 messages converge on one highest-sequence complete profile', async t => {
  const { env, sqlite } = fixture(t);
  const sequences = [12, 2, 9, 6, 12, 3, 8, 1, 11, 7, 4, 10, 5];
  const final = { version: 'final-12', bottom_bar: 'os4', tablet_mode: 'tablet', tablet_split: 'enabled', home_layout: 'fill' };
  const responses = await Promise.all(sequences.map(sequence => worker.fetch(post('/v1/appearance', sequence === 12 ? v2(sequence, final) : sequence % 2 === 0 ? report(sequence) : v2(sequence)), env, {})));
  assert.ok(responses.every(response => response.status === 204));
  assert.equal(row(sqlite).sequence, 12);
  assert.equal(row(sqlite).appearance, 'miuix');
  assert.deepEqual(profile(sqlite), ['final-12', 'os4', 'tablet', 'enabled', 'fill', 'enabled', '100', 'enabled', 'disabled']);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 1);
});

test('0002 adds nullable constrained columns without changing existing rows or 0001', t => {
  const sqlite = new DatabaseSync(':memory:'); t.after(() => sqlite.close());
  sqlite.exec(readFileSync(new URL('../migrations/0001_appearance.sql', import.meta.url), 'utf8'));
  sqlite.prepare('INSERT INTO installations VALUES (?, ?, ?, ?, ?)').run('a'.repeat(64), 'classic', 9, 1_800_000_000_000, 0);
  sqlite.prepare('INSERT INTO installations VALUES (?, ?, ?, ?, ?)').run('b'.repeat(64), null, 11, 1_800_000_000_000, 1);
  const before = sqlite.prepare('SELECT * FROM installations ORDER BY id_hash').all();
  const url = new URL('../migrations/0002_dimensions.sql', import.meta.url);
  assert.ok(existsSync(url), 'new additive migration must exist');
  sqlite.exec(readFileSync(url, 'utf8'));
  const info = sqlite.prepare('PRAGMA table_info(installations)').all();
  // This file deliberately applies only 0002 after the original 0001 schema.
  // The shared fixture separately proves the later live-schema migration columns.
  assert.deepEqual(info.map(column => column.name), ['id_hash', 'appearance', 'sequence', 'last_seen', 'opted_out', 'version_name', 'bottom_bar_style', 'tablet_mode', 'tablet_split', 'home_layout']);
  for (const name of columns.slice(0, 5)) {
    const column = info.find(value => value.name === name);
    assert.equal(column.notnull, 0); assert.equal(column.dflt_value, null);
  }
  for (const [index, record] of sqlite.prepare('SELECT * FROM installations ORDER BY id_hash').all().entries()) {
    assert.deepEqual(columns.slice(0, 5).map(key => record[key]), [null, null, null, null, null]);
    for (const key of Object.keys(before[index])) assert.equal(record[key], before[index][key]);
  }
  for (const [name, invalid] of [['version_name', '<script>'], ['version_name', 'a'.repeat(65)], ['version_name', ''], ['version_name', 'a\u0000b'], ['bottom_bar_style', 'side'], ['tablet_mode', 'auto'], ['tablet_split', 'yes'], ['home_layout', 'wide']]) {
    assert.throws(() => sqlite.prepare('UPDATE installations SET ' + name + ' = ? WHERE opted_out = 0').run(invalid), /CHECK/);
  }
  assert.throws(() => sqlite.exec(readFileSync(url, 'utf8')), /duplicate column/);
});
