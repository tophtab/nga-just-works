import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../src/index.mjs';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { BASE, ID, OTHER_ID, accessContext, fixture, post } from './local-d1.mjs';

const profile = { version: '7.0.0', bottom_bar: 'not_applicable', tablet_mode: 'phone',
  tablet_split: 'not_applicable', home_layout: 'not_applicable', predictive_back: 'disabled',
  auto_clear_cache: '0', board_tabs: 'enabled', auto_check_updates: 'enabled' };
const requestStats = (env, query = '') => worker.fetch(new Request(BASE + '/admin/api/stats' + query), env, accessContext());
const report = (env, id, sequence, appearance, details = profile) => worker.fetch(post('/v1/appearance', {
  installation_id: id, sequence, appearance, details,
}), env, {});
const midnight = date => Date.parse(date + 'T00:00:00+08:00');

test('current Android nine-field profile supports all three appearances and preserves daily controls', async t => {
  const { env } = fixture(t);
  t.mock.method(Date, 'now', () => midnight('2027-01-01') + 60_000);
  assert.equal((await report(env, ID, 1, 'classic')).status, 204);
  assert.equal((await report(env, OTHER_ID, 1, 'expressive')).status, 204,
    'the actual current client reports expressive as root appearance');
  assert.equal((await report(env, '00000000-0000-4000-8000-000000000003', 1, 'miuix', { ...profile, bottom_bar: 'os4' })).status, 204);
  const response = await requestStats(env);
  assert.equal(response.status, 200);
  const data = await response.json();
  assert.deepEqual([data.total, data.classic, data.expressive, data.miuix], [3, 1, 1, 1]);
  for (const [name, key] of [['predictive_back', 'disabled'], ['auto_clear_cache', '0'], ['board_tabs', 'enabled'], ['auto_check_updates', 'enabled']]) {
    assert.equal(data[name].find(row => row.key === key).count, 3);
  }
  const html = await (await worker.fetch(new Request(BASE + '/admin'), env, accessContext())).text();
  for (const name of ['total','appearance','versions','bottom_bar','tablet_mode','tablet_split','home_layout','predictive_back','auto_clear_cache','board_tabs','auto_check_updates']) {
    for (const suffix of ['chart','days-7','days-30','chart-bar','chart-line']) assert.ok(html.includes('id="' + name + '-' + suffix + '"'), name + '-' + suffix);
  }
  assert.ok(html.includes('每日新增安装'));
});

test('daily new installs count first server receipt once across Beijing midnight, retries and withdrawal', async t => {
  const { env, sqlite } = fixture(t);
  let now = midnight('2027-01-01') + 86_399_999;
  t.mock.method(Date, 'now', () => now);
  assert.equal((await report(env, ID, 1, 'classic')).status, 204);
  now++;
  assert.equal((await report(env, ID, 1, 'classic')).status, 204);
  assert.equal((await report(env, ID, 2, 'miuix', { ...profile, bottom_bar: 'os4' })).status, 204);
  assert.equal((await report(env, OTHER_ID, 1, 'classic')).status, 204);
  const data = await (await requestStats(env, '?days=30')).json();
  assert.deepEqual(data.daily_new_installs.slice(-2), [{date:'2027-01-01',count:1}, {date:'2027-01-02',count:1}]);
  assert.equal(data.daily_new_installs.length, 30);
  assert.deepEqual(data.daily.slice(-2).map(row => [row.date,row.total]), [['2027-01-01',1],['2027-01-02',2]]);
  const original = sqlite.prepare('SELECT first_seen FROM installations WHERE sequence=2').get().first_seen;
  assert.equal(original, midnight('2027-01-01') + 86_399_999);
  await worker.fetch(post('/v1/opt-out', {installation_id:ID,sequence:3}), env, {});
  assert.equal(sqlite.prepare('SELECT first_seen FROM installations WHERE sequence=3').get().first_seen, 0);
  await report(env, ID, 4, 'classic');
  const after = await (await requestStats(env)).json();
  assert.deepEqual(after.daily_new_installs.slice(-2), [{date:'2027-01-01',count:0},{date:'2027-01-02',count:1}], 'rejoining must not invent another installation');
});

test('additive upgrade preserves old identity, sequence and history without inventing new installations', async t => {
  const db = new DatabaseSync(':memory:'); t.after(() => db.close());
  for (const migration of ['0001_appearance.sql','0002_dimensions.sql','0003_daily_history.sql']) {
    db.exec(readFileSync(new URL('../migrations/' + migration, import.meta.url),'utf8'));
  }
  db.prepare('INSERT INTO installations (id_hash,appearance,sequence,last_seen,opted_out,daily_history) VALUES (?,?,?,?,?,?)')
    .run('a'.repeat(64),'classic',42,midnight('2027-01-01'),0,'{"2027-01-01":["classic",null,null,null,null,null,null,null,null,null]}');
  const before = { ...db.prepare('SELECT * FROM installations').get() };
  db.exec(readFileSync(new URL('../migrations/0004_expressive_new_installs.sql',import.meta.url),'utf8'));
  const after = db.prepare('SELECT * FROM installations').get();
  for (const [key,value] of Object.entries(before)) assert.equal(after[key],value);
  assert.equal(after.ui_style,null); assert.equal(after.first_seen,0);
  assert.throws(() => db.exec("UPDATE installations SET appearance='expressive'"),/CHECK/);

  const {env,sqlite} = fixture(t);
  t.mock.method(Date,'now',() => midnight('2027-01-02'));
  await report(env,ID,1,'classic');
  sqlite.exec('UPDATE installations SET first_seen=0');
  await report(env,ID,2,'expressive');
  const data = await (await requestStats(env,'?days=7')).json();
  assert.equal(data.expressive,1);
  assert.equal(data.daily_new_installs.length,7);
  assert.ok(data.daily_new_installs.every(row=>row.count===0),'old installation upgrades remain unknown, not new');
  assert.equal(data.daily.at(-1).expressive,1);
});

test('daily aggregates reject truncated, duplicate, unsafe and out-of-window groups', async t => {
  const {env,db} = fixture(t);
  let now = midnight('2027-01-01'); t.mock.method(Date,'now',()=>now);
  await report(env,ID,1,'classic');
  now += 86400000; await report(env,OTHER_ID,1,'expressive');
  const actualBatch = db.batch.bind(db);
  const transformations = [
    rows=>rows.slice(0,1),
    rows=>[rows[0],rows[0]],
    rows=>rows.map(row=>({...row,count:'1'})),
    rows=>rows.map(row=>({...row,count:Number.MAX_SAFE_INTEGER+1})),
    rows=>rows.map(row=>({...row,total:3})),
    rows=>rows.map(row=>({...row,day:'1900-01-01'})),
  ];
  for (const transform of transformations) {
    env.DB = {...db,batch:async statements=>{
      const results=await actualBatch(statements);
      results[2]={...results[2],results:transform(results[2].results)};
      return results;
    }};
    const result=await requestStats(env,'?days=30');
    assert.equal(result.status,503); assert.deepEqual(await result.json(),{error:'service_unavailable'});
  }
});

test('daily aggregates reject malformed JSON, non-10-element arrays, and null appearance entries', async t => {
  const { env, db } = fixture(t);
  const now = midnight('2027-01-01');
  t.mock.method(Date, 'now', () => now);
  await report(env, ID, 1, 'classic');
  const actualBatch = db.batch.bind(db);
  const invalidProfiles = [
    '{malformed',
    'not-json',
    '{}',
    'null',
    JSON.stringify(['classic']),
    JSON.stringify(['classic', null, null, null, null, null, null, null, null]),
    JSON.stringify(['classic', null, null, null, null, null, null, null, null, null, null]),
    JSON.stringify([null, null, null, null, null, null, null, null, null, null]),
    JSON.stringify(['', null, null, null, null, null, null, null, null, null]),
    null,
    123,
  ];
  for (const badProfile of invalidProfiles) {
    env.DB = {
      ...db,
      batch: async statements => {
        const results = await actualBatch(statements);
        results[2] = {
          ...results[2],
          results: results[2].results.map(row => ({ ...row, profile: badProfile })),
        };
        return results;
      },
    };
    const result = await requestStats(env, '?days=30');
    assert.equal(result.status, 503, `expected 503 for profile=${String(badProfile)}`);
    assert.deepEqual(await result.json(), { error: 'service_unavailable' });
  }
});

test('admin stats queries use installations_active_last_seen composite index and DAILY_STATS_SQL groups by day, profile', async t => {
  const { env, sqlite, batchCalls } = fixture(t);
  const now = midnight('2027-01-15');
  t.mock.method(Date, 'now', () => now);
  await report(env, ID, 1, 'classic');
  const response = await requestStats(env, '?days=30');
  assert.equal(response.status, 200);
  assert.equal(batchCalls.length, 1);
  assert.equal(batchCalls[0].count, 3);

  const [statsSql, firstProfileSql, dailyStatsSql] = batchCalls[0].sql;
  assert.ok(!/json_extract|json_array_length/i.test(dailyStatsSql), 'DAILY_STATS_SQL must not call json_extract or json_array_length');
  assert.match(dailyStatsSql, /GROUP BY day, profile/i);

  const indexes = sqlite.prepare('PRAGMA index_list(installations)').all().map(row => row.name);
  assert.ok(indexes.includes('installations_last_seen'), 'existing installations_last_seen index must be preserved');
  assert.ok(indexes.includes('installations_active_last_seen'), 'new composite index must exist');

  const cutoff = now - 30 * 86_400_000;
  const firstDay = midnight('2026-12-17');
  const plans = [
    ['STATS_SQL', statsSql, [cutoff]],
    ['FIRST_PROFILE_SQL', firstProfileSql, [cutoff, firstDay, now]],
    ['DAILY_STATS_SQL', dailyStatsSql, [cutoff, '2026-12-17', '2027-01-15']],
  ];
  for (const [name, sql, params] of plans) {
    const details = sqlite.prepare('EXPLAIN QUERY PLAN ' + sql).all(...params).map(row => row.detail).join('\n');
    assert.match(details, /installations_active_last_seen/, `${name} must use installations_active_last_seen, got:\n${details}`);
  }
  const prunePlan = sqlite.prepare('EXPLAIN QUERY PLAN DELETE FROM installations WHERE last_seen < ?')
    .all(cutoff).map(row => row.detail).join('\n');
  assert.match(prunePlan, /installations_last_seen/, `pruneExpired must still use installations_last_seen, got:\n${prunePlan}`);
});

test('new install calendar window and future times do not silently shift with device time or style', async t => {
  const {env,sqlite}=fixture(t);
  const now=midnight('2027-02-01')+12345; t.mock.method(Date,'now',()=>now);
  await report(env,ID,1,'expressive');
  await report(env,OTHER_ID,1,'classic');
  sqlite.prepare('UPDATE installations SET first_seen=? WHERE sequence=1 AND ui_style=?')
    .run(midnight('2027-01-03'),'expressive');
  let data=await (await requestStats(env,'?days=30')).json();
  assert.deepEqual(data.daily_new_installs[0],{date:'2027-01-03',count:1});
  assert.deepEqual(data.daily_new_installs.at(-1),{date:'2027-02-01',count:1});
  sqlite.prepare('UPDATE installations SET first_seen=? WHERE ui_style=?').run(midnight('2027-01-03')-1,'expressive');
  sqlite.prepare('UPDATE installations SET first_seen=? WHERE ui_style=?').run(now+1,'classic');
  data=await (await requestStats(env)).json();
  assert.ok(data.daily_new_installs.every(row=>row.count===0));
});

test('statistics expose truthful new and stock cohort distributions', async t => {
  const { env, sqlite } = fixture(t);
  const now = midnight('2027-02-10') + 60_000;
  t.mock.method(Date, 'now', () => now);
  const first = { ...profile, version: '7.0.0', predictive_back: 'enabled', auto_clear_cache: '50' };
  const current = { ...profile, version: '7.0.1', predictive_back: 'disabled', auto_clear_cache: '200' };
  assert.equal((await report(env, ID, 1, 'classic', first)).status, 204);
  assert.equal((await report(env, ID, 2, 'expressive', current)).status, 204);
  assert.equal((await report(env, OTHER_ID, 1, 'miuix', { ...current, version: '7.0.2', auto_clear_cache: '100', bottom_bar: 'os4' })).status, 204);
  sqlite.prepare('UPDATE installations SET first_seen = 0 WHERE ui_style = ?').run('miuix');
  const data = await (await requestStats(env)).json();
  assert.equal(data.cohorts.new.total, 1);
  assert.equal(data.cohorts.stock.total, 2);
  assert.equal(data.cohorts.new.classic, 1);
  assert.equal(data.cohorts.new.expressive, 0);
  assert.equal(data.cohorts.stock.expressive, 1);
  assert.equal(data.cohorts.stock.miuix, 1);
  assert.equal(data.cohorts.new.versions.find(row => row.key === '7.0.0').count, 1);
  assert.equal(data.cohorts.new.predictive_back.find(row => row.key === 'enabled').count, 1);
  assert.equal(data.cohorts.stock.versions.find(row => row.key === '7.0.1').count, 1);
  assert.equal(data.cohorts.stock.auto_clear_cache.find(row => row.key === '200').count, 1);
});

test('an active installation keeps stock but drops its first profile beyond the retained calendar window', async t => {
  const { env, sqlite } = fixture(t);
  let now = midnight('2027-03-01');
  t.mock.method(Date, 'now', () => now);
  assert.equal((await report(env, ID, 1, 'classic')).status, 204);
  now = midnight('2027-03-30');
  assert.equal((await report(env, ID, 2, 'expressive')).status, 204);
  assert.equal((await (await requestStats(env, '?days=30')).json()).daily_new_profiles[0].classic, 1);
  now = midnight('2027-03-31');
  assert.equal((await report(env, ID, 3, 'expressive')).status, 204);
  const data = await (await requestStats(env, '?days=30')).json();
  assert.equal(data.cohorts.new.total, 0);
  assert.equal(data.cohorts.stock.expressive, 1);
  assert.equal(sqlite.prepare('SELECT first_profile FROM installations').get().first_profile, null);
});

test('new dimensions keep the first event and account for unknown legacy profiles on their actual Beijing day', async t => {
  const { env, sqlite } = fixture(t);
  const today = midnight('2027-03-03');
  let now = today - 1;
  t.mock.method(Date, 'now', () => now);
  sqlite.prepare(`INSERT INTO installations (id_hash,appearance,sequence,last_seen,opted_out,first_seen)
    VALUES (?, 'classic', 1, ?, 0, ?)`).run('f'.repeat(64), now, now);
  assert.equal((await report(env, ID, 1, 'miuix', { ...profile, bottom_bar: 'liquid', version: '7.1.0' })).status, 204);
  now = today;
  assert.equal((await report(env, ID, 2, 'classic', { ...profile, version: '7.2.0' })).status, 204);
  assert.equal((await worker.fetch(post('/v1/appearance', { installation_id: OTHER_ID, sequence: 1, appearance: 'expressive' }), env, {})).status, 204);
  assert.equal((await report(env, OTHER_ID, 2, 'classic')).status, 204);

  const response = await requestStats(env, '?days=7');
  assert.equal(response.status, 200);
  const data = await response.json();
  assert.deepEqual(data.daily_new_installs.slice(-2), [{date:'2027-03-02',count:2}, {date:'2027-03-03',count:1}]);
  assert.ok(Array.isArray(data.daily_new_profiles), 'Admin API must return the daily first-report distributions');
  assert.deepEqual(data.daily_new_profiles.map(row => [row.date, row.total]), data.daily_new_installs.map(row => [row.date, row.count]));
  const [yesterday, newest] = data.daily_new_profiles.slice(-2);
  assert.deepEqual([yesterday.miuix, yesterday.appearance_unknown, newest.expressive], [1, 1, 1]);
  assert.equal(yesterday.bottom_bar.find(bucket => bucket.key === 'liquid').count, 1);
  assert.equal(newest.versions.find(bucket => bucket.key === null).count, 1);
  assert.equal(data.cohorts.new.versions.find(bucket => bucket.key === null).count, 2);
  assert.equal(data.cohorts.new.versions.some(bucket => bucket.key === '7.2.0'), false);
  assert.deepEqual([data.cohorts.stock.classic, data.cohorts.stock.miuix], [3, 0]);

  assert.equal((await worker.fetch(post('/v1/opt-out', { installation_id: ID, sequence: 3 }), env, {})).status, 204);
  assert.equal((await report(env, ID, 4, 'miuix', { ...profile, bottom_bar: 'os4' })).status, 204);
  const after = await (await requestStats(env, '?days=7')).json();
  assert.deepEqual(after.daily_new_installs.slice(-2).map(row => row.count), [1, 1]);
  assert.equal(after.cohorts.new.miuix, 0);
});

test('first-profile aggregates fail closed on malformed D1 result, truncation, out-of-window day, overflow and sum > stock.total', async t => {
  const { env, db } = fixture(t);
  let now = midnight('2027-01-01');
  t.mock.method(Date, 'now', () => now);
  await report(env, ID, 1, 'classic');
  now += 86_400_000;
  await report(env, OTHER_ID, 1, 'expressive');
  const actualBatch = db.batch.bind(db);

  for (const badResult of [null, {}, { success: false, results: [] }, { success: true, results: null }]) {
    env.DB = {
      ...db,
      batch: async statements => {
        const results = await actualBatch(statements);
        results[1] = badResult;
        return results;
      },
    };
    const response = await requestStats(env, '?days=7');
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), { error: 'service_unavailable' });
  }

  const transformations = [
    rows => rows.slice(0, 1), // all_groups truncation omitting a full day
    rows => rows.map(row => ({ ...row, all_groups: rows.length + 1 })),
    rows => rows.map(row => ({ ...row, day: '1900-01-01' })), // out-of-window date
    rows => rows.map(row => ({ ...row, count: 2, total: 2 })), // sum (4) > stock.total (2)
    rows => rows.map(row => ({ ...row, count: Number.MAX_SAFE_INTEGER, total: Number.MAX_SAFE_INTEGER })),
    rows => rows.map(row => ({ ...row, count: '1' })),
    rows => [rows[0], rows[0]],
  ];
  for (const transform of transformations) {
    env.DB = {
      ...db,
      batch: async statements => {
        const results = await actualBatch(statements);
        results[1] = { ...results[1], results: transform(results[1].results) };
        return results;
      },
    };
    for (const query of ['', '?days=7']) {
      const response = await requestStats(env, query);
      assert.equal(response.status, 503);
      assert.deepEqual(await response.json(), { error: 'service_unavailable' });
    }
  }
});

test('first-profile aggregates reject corrupted first_profile JSON and invalid profile shapes with 503', async t => {
  const { env, db } = fixture(t);
  const now = midnight('2027-01-01');
  t.mock.method(Date, 'now', () => now);
  await report(env, ID, 1, 'classic');
  const actualBatch = db.batch.bind(db);

  const invalidProfiles = [
    '{malformed',
    'not-json',
    '{}',
    'null',
    JSON.stringify(['classic']),
    JSON.stringify(['classic', null, null, null, null, null, null, null, null]),
    JSON.stringify(['classic', null, null, null, null, null, null, null, null, null, null]),
    JSON.stringify([null, null, null, null, null, null, null, null, null, null]),
    JSON.stringify(['', null, null, null, null, null, null, null, null, null]),
    123,
  ];
  for (const badProfile of invalidProfiles) {
    env.DB = {
      ...db,
      batch: async statements => {
        const results = await actualBatch(statements);
        results[1] = {
          ...results[1],
          results: results[1].results.map(row => ({ ...row, first_profile: badProfile })),
        };
        return results;
      },
    };
    const response = await requestStats(env, '?days=7');
    assert.equal(response.status, 503, `expected 503 for first_profile=${String(badProfile)}`);
    assert.deepEqual(await response.json(), { error: 'service_unavailable' });
  }
});

test('cached first-profile aggregation preserves exact equivalence across zero-new days, repeated profiles and NULL legacy rows', async t => {
  const { env, sqlite } = fixture(t);
  let now = midnight('2027-04-01') + 60_000;
  t.mock.method(Date, 'now', () => now);

  // Day 1 (2027-04-01): two installations with identical first_profile + one legacy NULL first_profile
  await report(env, '00000000-0000-4000-8000-000000000011', 1, 'classic');
  await report(env, '00000000-0000-4000-8000-000000000012', 1, 'classic');
  sqlite.prepare(`INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out, first_seen, first_profile)
    VALUES (?, 'classic', 1, ?, 0, ?, NULL)`).run('e'.repeat(64), now, now);

  // Day 2 (2027-04-02): zero new installs

  // Day 3 (2027-04-03): same classic first_profile repeats across days + one expressive + one legacy NULL
  now = midnight('2027-04-03') + 60_000;
  await report(env, '00000000-0000-4000-8000-000000000013', 1, 'classic');
  await report(env, '00000000-0000-4000-8000-000000000014', 1, 'expressive');
  sqlite.prepare(`INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out, first_seen, first_profile)
    VALUES (?, 'miuix', 1, ?, 0, ?, NULL)`).run('d'.repeat(64), now, now);

  const summaryResp = await requestStats(env);
  assert.equal(summaryResp.status, 200);
  const summary = await summaryResp.json();
  assert.equal(summary.daily_new_install_window_days, 30);
  assert.deepEqual(summary.daily_new_installs.slice(-3), [
    { date: '2027-04-01', count: 3 },
    { date: '2027-04-02', count: 0 },
    { date: '2027-04-03', count: 3 },
  ]);
  assert.equal(summary.cohorts.new.total, 6);
  assert.equal(summary.cohorts.new.classic, 3);
  assert.equal(summary.cohorts.new.expressive, 1);
  assert.equal(summary.cohorts.new.miuix, 0);
  assert.equal(summary.cohorts.new.appearance_unknown, 2);

  const dailyResp = await requestStats(env, '?days=7');
  assert.equal(dailyResp.status, 200);
  const daily = await dailyResp.json();
  assert.deepEqual(daily.daily_new_installs.slice(-3), [
    { date: '2027-04-01', count: 3 },
    { date: '2027-04-02', count: 0 },
    { date: '2027-04-03', count: 3 },
  ]);
  assert.equal(daily.daily_new_profiles.length, 7);
  const [day1, day2, day3] = daily.daily_new_profiles.slice(-3);
  assert.equal(day1.observed, true);
  assert.deepEqual([day1.total, day1.classic, day1.expressive, day1.appearance_unknown], [3, 2, 0, 1]);
  assert.equal(day2.observed, true);
  assert.deepEqual([day2.total, day2.classic, day2.expressive, day2.appearance_unknown], [0, 0, 0, 0]);
  assert.equal(day3.observed, true);
  assert.deepEqual([day3.total, day3.classic, day3.expressive, day3.appearance_unknown], [3, 1, 1, 1]);
  assert.deepEqual(daily.cohorts.new, summary.cohorts.new);
});