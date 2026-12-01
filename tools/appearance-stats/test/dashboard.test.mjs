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
function runPage(html, fetchImpl) {
  const match = html.match(/<script nonce="[^"]+">([\s\S]*?)<\/script>/);
  assert.ok(match, 'dashboard must contain its nonce-authorized controller');
  const elements = new Map();
  const element = id => {
    if (!elements.has(id)) {
      const state = { textContent: '—', disabled: false, attributes: {}, listeners: {}, setAttribute(name, value) { this.attributes[name] = value; }, addEventListener(name, fn) { this.listeners[name] = fn; } };
      Object.defineProperty(state, 'innerHTML', { set() { throw new Error('unsafe innerHTML must never be used'); } });
      elements.set(id, state);
    }
    return elements.get(id);
  };
  const fetchCalls = [];
  const context = vm.createContext({
    document: { getElementById: element },
    Intl, Date, Number, Error,
    fetch(url, options) { fetchCalls.push({ url, options }); return fetchImpl(url, options); },
  });
  vm.runInContext(match[1], context, { timeout: 1000 });
  return { element, fetchCalls, async settle() { for (let i = 0; i < 8; i++) await new Promise(resolve => setImmediate(resolve)); } };
}

const stats = (total = 0, classic = 0, miuix = 0) => ({ window_days: 30, as_of: '2027-01-15T08:00:00.000Z', total, classic, miuix });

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
    for (const text of ['外观统计', '经典', 'Miuix', '30 天', '刷新', '统计截至', '活跃安装']) assert.ok(html.includes(text), text);
    assert.ok(!/自愿|主动同意|默认关闭/.test(html));
    assert.ok(!/<table|<iframe|<img|https?:\/\/|@import|innerHTML|document\.write\(/i.test(html));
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

test('page controller fetches only same-origin stats with no cache and renders empty percentages as zero', async t => {
  const { html } = await dashboard(t);
  const page = runPage(html, async () => Response.json(stats()));
  await page.settle();
  assert.equal(page.fetchCalls.length, 1);
  assert.equal(page.fetchCalls[0].url, '/admin/api/stats');
  assert.equal(page.fetchCalls[0].options.credentials, 'same-origin');
  assert.equal(page.fetchCalls[0].options.cache, 'no-store');
  assert.equal(page.fetchCalls[0].options.redirect, 'error');
  for (const id of ['total', 'classic-count', 'miuix-count']) assert.equal(page.element(id).textContent, '0');
  for (const id of ['classic-percent', 'miuix-percent']) assert.equal(page.element(id).textContent, '0.0%');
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

test('production module has no dependency imports, request logs, raw identity display or HTML sinks', () => {
  const source = readFileSync(new URL('../src/index.mjs', import.meta.url), 'utf8');
  assert.ok(!/^import\s/m.test(source));
  assert.ok(!/console\s*\.|innerHTML|outerHTML|insertAdjacentHTML|document\.write|localStorage|sessionStorage/i.test(source));
  assert.ok(!/CF-Connecting-IP|User-Agent|Cf-Access-Jwt-Assertion|Cf-Access-Authenticated-User-Email/.test(source));
});
