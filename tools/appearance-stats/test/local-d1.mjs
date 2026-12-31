// Local test adapter only. Executes the production SQL on real Node SQLite.
// It does NOT emulate Cloudflare runtime, Access or distributed rate limiting.
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';

export function localD1() {
  const sqlite = new DatabaseSync(':memory:');
  for (const name of ['0001_appearance.sql', '0002_dimensions.sql', '0003_daily_history.sql', '0004_expressive_new_installs.sql', '0005_first_profile.sql', '0006_navigation_style.sql', '0007_active_last_seen_index.sql']) {
    sqlite.exec(readFileSync(new URL('../migrations/' + name, import.meta.url), 'utf8'));
  }
  const calls = [];
  const batchCalls = [];
  const db = {
    async batch(statements) {
      batchCalls.push({ method: 'batch', sql: statements.map(statement => statement.sql), count: statements.length });
      sqlite.exec('BEGIN');
      try {
        const results = statements.map(statement => statement.allSync());
        sqlite.exec('COMMIT');
        return results;
      } catch (error) { sqlite.exec('ROLLBACK'); throw error; }
    },
    prepare(sql) {
      const statement = sqlite.prepare(sql);
      let values = [];
      const prepared = {
        sql,
        bind(...params) { values = params; return prepared; },
        allSync() {
          calls.push({ method: 'all', sql, values });
          return { success: true, results: statement.all(...values).map(row => ({ ...row })) };
        },
        async run() {
          calls.push({ method: 'run', sql, values });
          const result = statement.run(...values);
          return { success: true, meta: { changes: Number(result.changes) }, results: [] };
        },
        async all() {
          calls.push({ method: 'all', sql, values });
          return { success: true, results: statement.all(...values).map(row => ({ ...row })) };
        },
        async first() {
          calls.push({ method: 'first', sql, values });
          const row = statement.get(...values);
          return row ? { ...row } : null;
        },
      };
      return prepared;
    },
  };
  return { db, sqlite, calls, batchCalls, close() { sqlite.close(); } };
}

export function localLimiter(result = { success: true }) {
  const calls = [];
  return {
    calls,
    async limit(options) {
      calls.push(options);
      if (result instanceof Error) throw result;
      return result;
    },
  };
}

export const BASE = 'https://nga-appearance-stats.ghr0229.workers.dev';
export const ID = 'd35e784a-205b-4ff4-8ce7-e7333e5b0320';
export const OTHER_ID = 'ac8ffd5b-aedd-45bc-bd78-d130a7a94adb';
// Public test fixture, never a deployment secret.
export const TEST_SALT = 'local-test-only-salt-not-for-deployment-32bytes';
export const accessContext = () => {
  const pending = [];
  return {
    access: { aud: 'local-test-only', getIdentity: async () => ({ email: 'owner@example.test' }) },
    waitUntil(promise) { pending.push(Promise.resolve(promise)); },
    pending,
    async flush() { await Promise.all(pending.splice(0)); },
  };
};
export function fixture(t) {
  const local = localD1();
  t.after(() => local.close());
  const env = {
    DB: local.db,
    IDENTITY_SALT: TEST_SALT,
    INSTALL_LIMITER: localLimiter(),
    WRITE_LIMITER: localLimiter(),
  };
  return { ...local, env };
}
export function post(path, payload, headers = {}) {
  return new Request(BASE + path, { method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, body: JSON.stringify(payload) });
}
export function report(sequence = 1, appearance = 'classic', installation_id = ID) {
  return { installation_id, sequence, appearance };
}
