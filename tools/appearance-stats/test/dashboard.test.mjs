import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { readFileSync } from 'node:fs';
import worker from '../src/index.mjs';
import { BASE, ID, accessContext, fixture, post, report } from './local-d1.mjs';

async function dashboard(t, path = '/admin') {
  const { env } = fixture(t);
  const response = await worker.fetch(new Request(BASE + path), env, accessContext());
  assert.equal(response.status, 200, 'authenticated owner must receive the dashboard');
  return { response, html: await response.text(), env };
}

// Controller-only local harness: executes the actual inline JS, not a browser DOM.
const compiledScripts = new Map();

function runPage(html, fetchImpl) {
  const match = html.match(/<script nonce="[^"]+">([\s\S]*?)<\/script>/);
  assert.ok(match, 'dashboard must contain its nonce-authorized controller');
  const source = match[1];
  let script = compiledScripts.get(source);
  if (!script) {
    script = new vm.Script(source);
    compiledScripts.set(source, script);
  }
  const elements = new Map();
  const node = (tagName, textContent = '') => {
    const state = { tagName, textContent, disabled: false, attributes: {}, listeners: {}, children: [],
      setAttribute(name, value) { this.attributes[name] = value; },
      addEventListener(name, fn) { this.listeners[name] = fn; },
      append(...children) { for (const child of children) this.children.push(...(child.tagName === '#fragment' ? child.children : [child])); },
      replaceChildren(...children) { this.children = []; this.append(...children); },
    };
    Object.defineProperty(state, 'innerHTML', { set() { throw new Error('unsafe innerHTML must never be used'); } });
    return state;
  };
  const element = id => {
    if (!elements.has(id)) elements.set(id, node('element', '—'));
    return elements.get(id);
  };
  const fetchCalls = [];
  const context = vm.createContext({
    document: { getElementById: element, createElement: tag => node(tag), createDocumentFragment: () => node('#fragment') },
    Intl, Date, Number, Error,
    fetch(url, options) { fetchCalls.push({ url, options }); return fetchImpl(url, options); },
  });
  script.runInContext(context, { timeout: 5000 });
  return { element, fetchCalls, async settle() { for (let i = 0; i < 8; i++) await new Promise(resolve => setImmediate(resolve)); } };
}

function midnight(date) { return Date.parse(date + 'T00:00:00+08:00'); }
const stats = (total = 0, classic = 0, miuix = 0, expressive = 0) => {
  const buckets = keys => [...keys.map(key => ({ key, count: 0 })), { key: null, count: total }];
  const fixed = {
    versions: [{ key: null, count: total }],
    bottom_bar: buckets(['classic', 'floating', 'os4', 'liquid', 'not_applicable']),
    tablet_mode: buckets(['phone', 'tablet']), tablet_split: buckets(['enabled', 'disabled', 'not_applicable']),
    home_layout: buckets(['fill', 'compact', 'not_applicable']),
    predictive_back: buckets(['enabled', 'disabled']), auto_clear_cache: buckets(['0', '50', '100', '200']),
    board_tabs: buckets(['enabled', 'disabled']), auto_check_updates: buckets(['enabled', 'disabled']),
  };
  const asOf = '2027-01-15T08:00:00.000Z';
  const dates = Array.from({ length: 30 }, (_, index) => new Date(Date.parse(asOf) + 8 * 3600000 - (29 - index) * 86400000).toISOString().slice(0, 10));
  return { window_days: 30, as_of: asOf, total, classic, expressive, miuix, ...fixed,
    daily_new_install_window_days: 30, daily_new_installs: dates.map(date => ({ date, count: 0 })),
    time_zone: 'Asia/Shanghai', history_days: 30, daily: dates.map(date => ({ date, observed: false })),
    daily_new_profiles: dates.map(date => ({ date, observed: true, total: 0, classic: 0, expressive: 0, miuix: 0,
      appearance_unknown: 0, ...Object.fromEntries(Object.entries(fixed).map(([name, entries]) => [name, entries.map(({key}) => ({key, count: 0}))])) })) };
};
const cells = (page, name) => page.element(name + '-rows').children.map(row => row.children.map(cell => cell.textContent));

test('admin and trailing slash are Access protected, and authenticated page is Chinese minimal HTML', async t => {
  const { env } = fixture(t);
  for (const path of ['/admin', '/admin/', '/admin/api/stats', '/admin/anything']) {
    for (const ctx of [undefined, {}, { access: null }]) {
      const response = await worker.fetch(new Request(BASE + path, { headers: { 'Cf-Access-Jwt-Assertion': 'forged', 'Cf-Access-Authenticated-User-Email': 'owner@example.test' } }), env, ctx);
      assert.equal(response.status, 403);
      assert.ok(!(await response.text()).includes('<html'));
    }
  }
  for (const path of ['/admin', '/admin/']) {
    const { html } = await dashboard(t, path);
    assert.match(html, /<html lang="zh-CN">/);
    for (const text of ['NGA 统计', '经典', 'Expressive', 'Miuix', '30 天', '刷新', '统计截至', '活跃安装', '每日新增安装']) assert.ok(html.includes(text), text);
    assert.ok(!/自愿|主动同意|默认关闭/.test(html));
    assert.ok(!/<iframe|<img|https?:\/\/|@import|innerHTML|document\.write\(/i.test(html));
    assert.ok(!html.includes(ID) && !html.includes('owner@example.test') && !html.includes('installation_id'));
  }
});

test('dashboard nonce and restrictive CSP match; no unsafe-inline, CDN, cookies or identifier reflection', async t => {
  const { response, html, env } = await dashboard(t);
  const csp = response.headers.get('Content-Security-Policy');
  const nonces = [...html.matchAll(/<(?:script|style) nonce="([^"]+)">/g)].map(match => match[1]);
  assert.equal(nonces.length, 2);
  assert.equal(nonces[0], nonces[1]);
  assert.ok(csp.includes("script-src 'nonce-" + nonces[0] + "'"));
  assert.ok(csp.includes("style-src 'nonce-" + nonces[0] + "'"));
  for (const value of ["default-src 'none'", "connect-src 'self'", "frame-ancestors 'none'", "base-uri 'none'", "form-action 'none'"]) assert.ok(csp.includes(value));
  assert.ok(!csp.includes('unsafe-inline') && !csp.includes('unsafe-eval'));
  assert.equal(response.headers.get('Content-Type'), 'text/html; charset=utf-8');
  assert.equal(response.headers.get('Cache-Control'), 'no-store');
  assert.equal(response.headers.get('Set-Cookie'), null);
  const another = await worker.fetch(new Request(BASE + '/admin?identity=' + encodeURIComponent('<svg onload=alert(1)>')), env, accessContext());
  const otherHtml = await another.text();
  assert.ok(!otherHtml.includes('<svg') && !otherHtml.includes(ID));
  assert.notEqual(otherHtml.match(/<script nonce="([^"]+)"/)[1], nonces[0]);
});

test('dashboard also fails closed when required bindings are absent', async t => {
  const { env } = fixture(t);
  delete env.IDENTITY_SALT;
  assert.equal((await worker.fetch(new Request(BASE + '/admin'), env, accessContext())).status, 503);
});

test('every metric has independent cohort, date window and display controls', async t => {
  const { html } = await dashboard(t);
  const names = ['total','appearance','versions','bottom_bar','tablet_mode','tablet_split','home_layout','predictive_back','auto_clear_cache','board_tabs','auto_check_updates'];
  assert.equal([...html.matchAll(/<canvas\s/g)].length, names.length);
  for (const name of names) {
    for (const suffix of ['chart','days-7','days-30','chart-bar','chart-line','cohort-new','cohort-stock']) assert.ok(html.includes('id="' + name + '-' + suffix + '"'), name + '-' + suffix);
    assert.match(html, new RegExp('id="' + name + '-chart"[^>]*aria-label="[^"]+按天统计"'));
  }
});

function setNewDay(data, index, count) {
  data.daily_new_installs[index].count = count;
  const row = data.daily_new_profiles[index];
  row.total = row.appearance_unknown = count;
  for (const value of Object.values(row)) {
    if (Array.isArray(value)) value.find(bucket => bucket.key === null).count = count;
  }
}

test('appearance table keeps counts and shares aligned and shows unknown first reports only for new installs', async t => {
  const { html } = await dashboard(t);
  const table = html.match(/<table aria-label="外观">([\s\S]*?)<\/table>/)?.[1];
  assert.ok(table, 'appearance summary uses the shared responsive table');
  assert.match(table, /<th scope="col">安装数<\/th><th scope="col">占比<\/th>/);
  const labels = [...table.matchAll(/<th scope="row">([^<]+)<\/th>/g)].map(match => match[1]);
  assert.deepEqual(labels, ['经典', 'Expressive', 'Miuix', '未知']);
  const data = stats(2, 0, 0, 2);
  setNewDay(data, 28, 1);
  setNewDay(data, 10, 1);
  const page = runPage(html, async () => Response.json(data));
  await page.settle();
  const unknown = page.element('appearance-unknown');
  assert.equal(unknown.hidden, true);
  assert.equal(page.element('expressive-percent').textContent, '100.0%');
  page.element('appearance-cohort-new').listeners.click();
  assert.equal(unknown.hidden, false);
  assert.equal(page.element('appearance_unknown-count').textContent, '1');
  assert.equal(page.element('appearance_unknown-percent').textContent, '100.0%');
  page.element('appearance-days-30').listeners.click();
  assert.equal(page.element('appearance_unknown-count').textContent, '2');
  page.element('appearance-cohort-stock').listeners.click();
  assert.equal(unknown.hidden, true);
  assert.equal(page.element('expressive-count').textContent, '2');
});

test('chart controls remain independent and retain each real daily selection after refresh', async t => {
  const { html } = await dashboard(t);
  let data = stats(2, 1, 0, 1);
  data.daily = data.daily.map(day => ({ ...day, observed: true, total: 2, classic: 1, expressive: 1, miuix: 0,
    ...Object.fromEntries(['versions','bottom_bar','tablet_mode','tablet_split','home_layout','predictive_back','auto_clear_cache','board_tabs','auto_check_updates'].map(name => [name, data[name]])) }));
  setNewDay(data, 28, 1);
  setNewDay(data, 29, 1);
  const page = runPage(html, async () => Response.json(data));
  await page.settle();

  const click = async id => page.element(id).listeners.click();
  await click('total-cohort-new');
  await click('total-days-30');
  await click('total-chart-line');
  await click('appearance-days-30');
  await click('appearance-chart-line');
  assert.equal(page.element('total-days-30').attributes['aria-pressed'], 'true');
  assert.equal(page.element('total-chart-line').attributes['aria-pressed'], 'true');
  assert.equal(page.element('appearance-days-30').attributes['aria-pressed'], 'true');
  assert.equal(page.element('appearance-chart-line').attributes['aria-pressed'], 'true');
  assert.equal(page.element('versions-days-7').attributes['aria-pressed'], 'true');
  assert.equal(page.element('versions-chart-bar').attributes['aria-pressed'], 'true');
  assert.equal(page.element('new_installs-count').textContent, '1');
  assert.match(page.element('total-readout').textContent, /2027-01-15.*1/);

  page.element('total-chart').listeners.keydown({ key: 'ArrowLeft', preventDefault() {} });
  const selected = page.element('total-readout').textContent;
  assert.match(selected, /2027-01-14.*1/);
  data = structuredClone(data);
  setNewDay(data, 28, 2);
  setNewDay(data, 29, 0);
  await click('refresh');
  await page.settle();
  assert.equal(page.element('total-readout').textContent, '2027-01-14 · 新增安装（首次上报） 2');
  assert.equal(page.element('new_installs-count').textContent, '0');
  assert.equal(page.element('total-days-30').attributes['aria-pressed'], 'true');
  assert.equal(page.element('total-chart-line').attributes['aria-pressed'], 'true');
  assert.equal(page.element('appearance-days-30').attributes['aria-pressed'], 'true');
  assert.equal(page.element('appearance-chart-line').attributes['aria-pressed'], 'true');
});

test('installation totals share a chart, and device metrics reuse one visible group panel', async t => {
  const { html, env } = await dashboard(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  const page = runPage(html, url => worker.fetch(new Request(BASE + url), env, accessContext()));
  await page.settle();
  assert.ok(!html.includes('id="new_installs-chart"'));
  assert.match(page.element('total-readout').textContent, /活跃安装 1/);
  await page.element('total-cohort-new').listeners.click();
  assert.match(page.element('total-readout').textContent, /新增安装（首次上报） 1/);
  assert.equal(page.element('total').textContent, '1');
  await page.element('tablet_mode-cohort-new').listeners.click();
  const change = value => page.element('device-metric').listeners.change({currentTarget: {value}});
  change('home_layout');
  assert.equal(page.element('tablet_mode-panel').hidden, true);
  assert.equal(page.element('home_layout-panel').hidden, false);
  assert.equal(page.element('home_layout-cohort-stock').attributes['aria-pressed'], 'true');
  change('tablet_mode');
  assert.equal(page.element('tablet_mode-panel').hidden, false);
  assert.equal(page.element('tablet_mode-cohort-new').attributes['aria-pressed'], 'true');
});

test('a metric switches its table and daily chart to first-report values while other metrics keep their view', async t => {
  const { html, env } = await dashboard(t);
  const first = { version: '7.1.0', bottom_bar: 'liquid', tablet_mode: 'phone',
    tablet_split: 'not_applicable', home_layout: 'not_applicable' };
  const current = { ...first, version: '7.2.0', bottom_bar: 'os4' };
  for (const [sequence, details] of [[1, first], [2, current]]) {
    assert.equal((await worker.fetch(post('/v1/appearance', { ...report(sequence, 'miuix'), details }), env, {})).status, 204);
  }
  const page = runPage(html, url => worker.fetch(new Request(BASE + url), env, accessContext()));
  await page.settle();
  assert.match(page.element('versions-readout').textContent, /7\.2\.0 1/);
  await page.element('versions-cohort-new').listeners.click();
  assert.equal(page.element('versions-cohort-new').attributes['aria-pressed'], 'true');
  assert.match(page.element('versions-readout').textContent, /7\.1\.0 1/);
  assert.doesNotMatch(page.element('versions-readout').textContent, /7\.2\.0/);
  assert.deepEqual(cells(page, 'versions')[0], ['7.1.0', '1', '100.0%']);
  assert.equal(page.element('appearance-cohort-stock').attributes['aria-pressed'], 'true');
  await page.element('refresh').listeners.click();
  assert.equal(page.element('versions-cohort-new').attributes['aria-pressed'], 'true');
  assert.match(page.element('versions-readout').textContent, /7\.1\.0 1/);
  assert.equal(page.fetchCalls.length, 2);
});

test('page controller fetches only same-origin stats with no cache and renders empty percentages as zero', async t => {
  const { html } = await dashboard(t);
  const page = runPage(html, async () => Response.json(stats()));
  await page.settle();
  assert.equal(page.fetchCalls.length, 1);
  assert.equal(page.fetchCalls[0].url, '/admin/api/stats?days=30');
  assert.equal(page.fetchCalls[0].options.credentials, 'same-origin');
  assert.equal(page.fetchCalls[0].options.cache, 'no-store');
  assert.equal(page.fetchCalls[0].options.redirect, 'error');
  for (const id of ['total', 'classic-count', 'expressive-count', 'miuix-count']) assert.equal(page.element(id).textContent, '0');
  for (const id of ['classic-percent', 'expressive-percent', 'miuix-percent']) assert.equal(page.element(id).textContent, '0.0%');
  assert.equal(page.element('new_installs-count').textContent, '0');
  assert.equal(page.element('as-of').attributes.datetime, stats().as_of);
  assert.match(page.element('status').textContent, /暂无/);
  assert.equal(page.element('refresh').disabled, false);
});

test('page renders real Worker/SQLite counts, percentages, server refresh time and manual refresh', async t => {
  const { html, env } = await dashboard(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  await worker.fetch(post('/v1/appearance', report(1, 'miuix', 'ea41d29e-95bd-40ef-a7f4-5304b2674b05')), env, {});
  const page = runPage(html, (url) => worker.fetch(new Request(BASE + url), env, accessContext()));
  await page.settle();
  assert.equal(page.element('total').textContent, '2');
  assert.equal(page.element('classic-count').textContent, '1');
  assert.equal(page.element('miuix-count').textContent, '1');
  assert.equal(page.element('classic-percent').textContent, '50.0%');
  assert.equal(page.element('miuix-percent').textContent, '50.0%');
  await worker.fetch(post('/v1/appearance', report(2, 'miuix')), env, {});
  assert.equal(typeof page.element('refresh').listeners.click, 'function');
  await page.element('refresh').listeners.click();
  await page.settle();
  assert.equal(page.fetchCalls.length, 2);
  assert.equal(page.element('total').textContent, '2');
  assert.equal(page.element('classic-count').textContent, '0');
  assert.equal(page.element('miuix-count').textContent, '2');
  assert.equal(page.element('miuix-percent').textContent, '100.0%');
  assert.ok(Number.isFinite(Date.parse(page.element('as-of').attributes.datetime)));
});

test('malicious API strings, bad totals, non-JSON and expired Access never enter HTML or fabricate zero', async t => {
  const { html } = await dashboard(t);
  const malicious = '</script><img src=x onerror=alert(1)>';
  for (const makeResponse of [
    () => Response.json({ ...stats(), as_of: malicious }),
    () => Response.json({ ...stats(), classic: malicious }),
    () => Response.json(stats(5, 1, 1)),
    () => Response.json({ ...stats(), window_days: 7 }),
    () => new Response(malicious, { status: 403 }),
    () => new Response('<html>login</html>'),
    () => { throw new Error(malicious); },
  ]) {
    const page = runPage(html, async () => makeResponse());
    await page.settle();
    assert.equal(page.element('total').textContent, '—');
    assert.match(page.element('status').textContent, /登录|重试/);
    assert.ok(!page.element('status').textContent.includes('<img'));
    assert.equal(page.element('refresh').disabled, false);
  }
});

test('refresh disables duplicate fetches and failures keep clearly marked last successful numbers', async t => {
  const { html } = await dashboard(t);
  let complete;
  const page = runPage(html, () => new Promise(resolve => { complete = resolve; }));
  assert.equal(page.element('refresh').disabled, true);
  await page.element('refresh').listeners.click();
  assert.equal(page.fetchCalls.length, 1);
  complete(Response.json(stats(4, 1, 3)));
  await page.settle();
  assert.equal(page.element('classic-percent').textContent, '25.0%');
  assert.equal(page.element('miuix-percent').textContent, '75.0%');
  const retry = page.element('refresh').listeners.click();
  complete(new Response('Unavailable', { status: 503 }));
  await retry;
  await page.settle();
  assert.equal(page.element('total').textContent, '4');
  assert.equal(page.element('as-of').attributes.datetime, stats().as_of);
  assert.match(page.element('status').textContent, /上次/);
  assert.equal(page.element('refresh').disabled, false);
});


test('dashboard has native responsive dimension tables and explicit Chinese counting semantics', async t => {
  const { html } = await dashboard(t);
  for (const name of ['versions', 'bottom_bar', 'tablet_mode', 'tablet_split', 'home_layout']) assert.ok(html.includes('id="' + name + '-rows"'), name);
  for (const text of ['应用版本', '底栏样式', '平板模式', '平板分栏', '首页布局', '未知', '不适用', '全部有效安装', '侧栏', '设置是否启用']) assert.ok(html.includes(text), text);
  assert.match(html, /<table/); assert.match(html, /scope="col"/); assert.match(html, /@media\(max-width/);
  assert.ok(!/innerHTML|<iframe|<img|https?:\/\//i.test(html));
});

test('page renders every distribution including exact version strings, unknown and not-applicable with total denominator', async t => {
  const { html, env } = await dashboard(t);
  await worker.fetch(post('/v1/appearance', report()), env, {});
  const details = { version: '__proto__', bottom_bar: 'floating', tablet_mode: 'phone', tablet_split: 'not_applicable', home_layout: 'not_applicable' };
  const classicDetails = { version: '__proto__', bottom_bar: 'not_applicable', tablet_mode: 'phone', tablet_split: 'not_applicable', home_layout: 'not_applicable',
    predictive_back: 'enabled', auto_clear_cache: '100', board_tabs: 'enabled', auto_check_updates: 'disabled' };
  assert.equal((await worker.fetch(post('/v1/appearance', { ...report(1, 'classic', '00000000-0000-4000-8000-000000000002'), details: classicDetails }), env, {})).status, 204);
  const page = runPage(html, url => worker.fetch(new Request(BASE + url), env, accessContext()));
  await page.settle();
  assert.deepEqual(cells(page, 'versions'), [['__proto__', '1', '50.0%'], ['未知（未上报）', '1', '50.0%']]);
  assert.ok(cells(page, 'bottom_bar').some(row => row[0] === '不适用（非 Miuix 外观）'));
  assert.ok(cells(page, 'tablet_split').some(row => row[0] === '不适用（手机模式）' && row[1] === '1' && row[2] === '50.0%'));
  assert.equal(page.element('total').textContent, '2');
});


test('a valid literal unknown version remains distinct from the NULL unknown bucket in the page', async t => {
  const { html } = await dashboard(t);
  const data = { ...stats(2, 1, 1), versions: [{ key: 'unknown', count: 1 }, { key: null, count: 1 }] };
  const page = runPage(html, async () => Response.json(data)); await page.settle();
  assert.deepEqual(cells(page, 'versions'), [['unknown', '1', '50.0%'], ['未知（未上报）', '1', '50.0%']]);
});

test('zero distributions display every fixed enum and unknown as 0.0 percent rather than inventing defaults', async t => {
  const { html } = await dashboard(t); const page = runPage(html, async () => Response.json(stats())); await page.settle();
  for (const name of ['versions', 'bottom_bar', 'tablet_mode', 'tablet_split', 'home_layout']) {
    const rows = cells(page, name); assert.ok(rows.length > 0); assert.ok(rows.every(row => row[1] === '0' && row[2] === '0.0%'));
    assert.ok(rows.some(row => row[0] === '未知（未上报）'));
  }
});

test('malicious versions, duplicate buckets, missing dimensions and unsafe or mismatched sums fail before rendering', async t => {
  const { html } = await dashboard(t);
  const malformed = [];
  for (const version of ['<img src=x onerror=alert(1)>', '1\n', '版本', 'x'.repeat(65)]) malformed.push({ ...stats(1, 1, 0), versions: [{ key: version, count: 1 }, { key: null, count: 0 }] });
  malformed.push({ ...stats(1, 1, 0), versions: [{ key: null, count: 0 }] });
  malformed.push({ ...stats(), versions: [{ key: null, count: 0 }, { key: null, count: 0 }] });
  malformed.push({ ...stats(), versions: [{ key: null, count: Number.MAX_SAFE_INTEGER + 1 }] });
  malformed.push({ ...stats(), versions: [{ key: null, count: '0' }] });
  malformed.push({ ...stats(), versions: [{ key: null, count: 0, html: '<svg>' }] });
  malformed.push({ ...stats(), bottom_bar: [{ key: 'side', count: 0 }, { key: null, count: 0 }] });
  malformed.push({ ...stats(), tablet_mode: undefined });
  malformed.push({ ...stats(1, 0, 0, 1), expressive: 0 });
  malformed.push({ ...stats(1, 0, 0, 1), daily_new_installs: stats(1, 0, 0, 1).daily_new_installs.slice(1) });
  malformed.push({ ...stats(1, 0, 0, 1), daily_new_installs: stats(1, 0, 0, 1).daily_new_installs.map((row, index) => index ? row : { ...row, count: -1 }) });
  malformed.push({ ...stats(1, 0, 0, 1), daily: stats(1, 0, 0, 1).daily.slice(1) });
  malformed.push({ ...stats(1, 0, 0, 1), daily: stats(1, 0, 0, 1).daily.map((row, index) => index ? row : { ...row, date: '1900-01-01' }) });
  for (const value of malformed) {
    const page = runPage(html, async () => Response.json(value)); await page.settle();
    assert.equal(page.element('total').textContent, '—'); assert.equal(cells(page, 'versions').length, 0);
    assert.match(page.element('status').textContent, /登录|重试/);
    assert.ok(!/<img|<svg/.test(page.element('status').textContent));
  }
});

test('invalid refresh preserves every last successful dimension without silently changing totals to zero', async t => {
  const { html } = await dashboard(t); let value = stats(2, 1, 1);
  const page = runPage(html, async () => Response.json(value)); await page.settle();
  const previous = cells(page, 'versions'); assert.ok(previous.length > 0);
  value = { ...stats(3, 1, 2), home_layout: [] };
  await page.element('refresh').listeners.click(); await page.settle();
  assert.equal(page.element('total').textContent, '2'); assert.deepEqual(cells(page, 'versions'), previous);
  assert.match(page.element('status').textContent, /上次/);
});

test('production module has no dependency imports, request logs, raw identity display or HTML sinks', () => {
  const source = readFileSync(new URL('../src/index.mjs', import.meta.url), 'utf8');
  assert.ok(!/^import\s/m.test(source));
  assert.ok(!/console\s*\.|innerHTML|outerHTML|insertAdjacentHTML|document\.write|localStorage|sessionStorage/i.test(source));
  assert.ok(!/CF-Connecting-IP|User-Agent|Cf-Access-Jwt-Assertion|Cf-Access-Authenticated-User-Email/.test(source));
});
