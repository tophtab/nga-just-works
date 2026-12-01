import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.mjs';
import { fixture, report, accessContext, BASE } from './local-d1.mjs';

const WINDOW = 30 * 24 * 60 * 60 * 1000;
function seedExpired(sqlite) {
  sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)')
    .run('0'.repeat(64), 'classic', 1, Date.now() - WINDOW - 60000, 0);
  sqlite.prepare('INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out) VALUES (?, ?, ?, ?, ?)')
    .run('1'.repeat(64), null, 1, Date.now() - WINDOW - 60000, 1);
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

test('authenticated statistics reads remove expired installations and tombstones', async t => {
  const { env, sqlite } = fixture(t);
  seedExpired(sqlite);
  const response = await worker.fetch(new Request(BASE + '/admin/api/stats'), env, accessContext());
  assert.equal(response.status, 200);
  assert.equal((await response.json()).total, 0);
  assert.equal(sqlite.prepare('SELECT COUNT(*) AS n FROM installations').get().n, 0);
});
