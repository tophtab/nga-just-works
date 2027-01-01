import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { resetPruneState } from '../src/index.mjs';
import { fixture, report, accessContext, BASE } from './local-d1.mjs';

const WINDOW = 30 * 24 * 60 * 60 * 1000;
const COOLDOWN = 3_600_000;
function seedExpired(sqlite, now = Date.now(), suffix = '') {
  sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)')
    .run(('0'.repeat(64 - suffix.length) + suffix), 'classic', 1, now - WINDOW - 60000, 0);
  sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)')
    .run(('1'.repeat(64 - suffix.length) + suffix), null, 1, now - WINDOW - 60000, 1);
}

test('appearance writes leave physical cleanup to the protected dashboard without a Cron slot', async t => {
  const { env, sqlite } = fixture(t);
  seedExpired(sqlite);
  const result = await worker.fetch(new Request(BASE + '/v1/appearance', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(report()),
  }), env, {});
  assert.equal(result.status, 204);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 3);
});

test('authenticated statistics reads remove expired installations and tombstones in background', async t => {
  resetPruneState();
  const { env, sqlite } = fixture(t);
  seedExpired(sqlite);
  const ctx = accessContext();
  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx);
  assert.equal(response.status, 200);
  assert.equal((await response.json()).total, 0);
  assert.equal(ctx.pending.length, 1);
  await ctx.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
});

test('GET /admin/api/stats excludes expired rows before background pruning completes and skips in-flight duplicates', async t => {
  resetPruneState();
  const { env, db, sqlite, calls } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  seedExpired(sqlite, now);

  let releasePrune;
  const gate = new Promise(resolve => { releasePrune = resolve; });
  env.DB = {
    batch: statements => db.batch(statements),
    prepare(sql) {
      const prepared = db.prepare(sql);
      const originalRun = prepared.run.bind(prepared);
      prepared.run = async () => {
        await gate;
        return originalRun();
      };
      return prepared;
    },
  };

  const ctx1 = accessContext();
  const response1 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx1);
  assert.equal(response1.status, 200);
  assert.equal((await response1.json()).total, 0);
  assert.equal(calls.length, 2);
  assert.equal(ctx1.pending.length, 1);
  // Expired rows remain physically present until the background prune completes.
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);

  // A concurrent request while pruning is in flight must not schedule a duplicate prune.
  const ctx2 = accessContext();
  const response2 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx2);
  assert.equal(response2.status, 200);
  assert.equal((await response2.json()).total, 0);
  assert.equal(ctx2.pending.length, 0);

  releasePrune();
  await ctx1.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
});

test('duplicate background pruning is skipped within cooldown and resumes after cooldown elapses', async t => {
  resetPruneState();
  const { env, sqlite, calls } = fixture(t);
  let now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  seedExpired(sqlite, now, 'a');

  const ctx1 = accessContext();
  const res1 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx1);
  assert.equal(res1.status, 200);
  assert.equal((await res1.json()).total, 0);
  assert.equal(ctx1.pending.length, 1);
  await ctx1.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);

  // Within cooldown: expired rows are still excluded from stats, but no background prune is scheduled.
  now += COOLDOWN - 1;
  seedExpired(sqlite, now, 'b');
  const callsBefore = calls.length;
  const ctx2 = accessContext();
  const res2 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx2);
  assert.equal(res2.status, 200);
  assert.equal((await res2.json()).total, 0);
  assert.equal(ctx2.pending.length, 0);
  assert.equal(calls.length - callsBefore, 2);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);

  // Once cooldown elapses: background prune runs again and physically deletes expired rows.
  now += 1;
  const ctx3 = accessContext();
  const res3 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx3);
  assert.equal(res3.status, 200);
  assert.equal((await res3.json()).total, 0);
  assert.equal(ctx3.pending.length, 1);
  await ctx3.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
});

test('background prune failure resets throttle state so a subsequent request retries without rejecting', async t => {
  resetPruneState();
  const { env, db, sqlite } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  seedExpired(sqlite, now);

  let failOnce = true;
  env.DB = {
    batch: statements => db.batch(statements),
    prepare(sql) {
      const prepared = db.prepare(sql);
      const originalRun = prepared.run.bind(prepared);
      prepared.run = async () => {
        if (failOnce) {
          failOnce = false;
          throw new Error('transient prune failure owner@example.test');
        }
        return originalRun();
      };
      return prepared;
    },
  };

  const ctx1 = accessContext();
  const res1 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx1);
  assert.equal(res1.status, 200);
  const body1 = await res1.text();
  assert.equal(JSON.parse(body1).total, 0);
  assert.ok(!body1.includes('owner@example.test'));
  assert.equal(ctx1.pending.length, 1);
  await assert.doesNotReject(() => ctx1.flush());
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);

  // Immediately retrying at the same timestamp succeeds because failure cleared throttle state.
  const ctx2 = accessContext();
  const res2 = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, ctx2);
  assert.equal(res2.status, 200);
  assert.equal((await res2.json()).total, 0);
  assert.equal(ctx2.pending.length, 1);
  await ctx2.flush();
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
});

test('missing ctx.waitUntil skips background pruning cleanly without throwing', async t => {
  resetPruneState();
  const { env, sqlite, calls } = fixture(t);
  const now = 1_800_000_000_000;
  t.mock.method(Date, 'now', () => now);
  seedExpired(sqlite, now);

  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, { access: { aud: 'local-test-only' } });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).total, 0);
  assert.equal(calls.length, 2);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 2);
});
