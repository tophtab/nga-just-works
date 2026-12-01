const UPSERT_SQL = `
  INSERT INTO installations (id_hash, appearance, sequence, last_seen, opted_out)
  VALUES (?, ?, ?, ?, ?)
  ON CONFLICT(id_hash) DO UPDATE SET
    appearance = excluded.appearance,
    sequence = excluded.sequence,
    last_seen = excluded.last_seen,
    opted_out = excluded.opted_out
  WHERE excluded.sequence > installations.sequence
`;

const WINDOW_DAYS = 30;
const WINDOW_MS = WINDOW_DAYS * 24 * 60 * 60 * 1000;
const STATS_SQL = `
  SELECT COUNT(*) AS total,
    COUNT(CASE WHEN appearance = 'classic' THEN 1 END) AS classic,
    COUNT(CASE WHEN appearance = 'miuix' THEN 1 END) AS miuix
  FROM installations
  WHERE opted_out = 0 AND last_seen >= ?
`;

async function hashIdentity(id, salt) {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    'raw', encoder.encode(salt), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'],
  );
  const digest = await crypto.subtle.sign('HMAC', key, encoder.encode(id));
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, '0')).join('');
}

const MAX_BODY_BYTES = 512;
const UUID_V4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

class RequestError extends Error {
  constructor(status) { super('Invalid request'); this.status = status; }
}

const RESPONSE_HEADERS = {
  'Cache-Control': 'no-store',
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'no-referrer',
  'Cross-Origin-Resource-Policy': 'same-origin',
  'Content-Security-Policy': "default-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
};

function response(body, status = 200, headers = {}) {
  return new Response(body, { status, headers: { ...RESPONSE_HEADERS, ...headers } });
}

function jsonResponse(value, status = 200, headers = {}) {
  return response(JSON.stringify(value), status, { 'Content-Type': 'application/json; charset=utf-8', ...headers });
}

function errorResponse(status, headers = {}) {
  const code = {
    400: 'invalid_request', 403: 'forbidden', 404: 'not_found', 405: 'method_not_allowed',
    413: 'payload_too_large', 415: 'unsupported_media_type', 429: 'rate_limited', 503: 'service_unavailable',
  }[status];
  return jsonResponse({ error: code }, status, status === 429 ? { 'Retry-After': '60', ...headers } : headers);
}

function requireBindings(env) {
  if (typeof env?.DB?.prepare !== 'function'
      || typeof env?.WRITE_LIMITER?.limit !== 'function'
      || typeof env?.INSTALL_LIMITER?.limit !== 'function'
      || typeof env?.IDENTITY_SALT !== 'string' || !env.IDENTITY_SALT.trim()
      || new TextEncoder().encode(env.IDENTITY_SALT).byteLength < 32) {
    throw new RequestError(503);
  }
}

async function useBudget(limiter, key) {
  const result = await limiter.limit({ key });
  if (result?.success === false) throw new RequestError(429);
  if (result?.success !== true) throw new RequestError(503);
}

function validCounts(counts) {
  return counts && ['total', 'classic', 'miuix'].every(name => Number.isSafeInteger(counts[name]) && counts[name] >= 0)
    && counts.total === counts.classic + counts.miuix;
}

async function readEvent(request, optedOut) {
  const contentType = (request.headers.get('Content-Type') ?? '').trim();
  if (!/^application\/json(?:\s*;\s*charset\s*=\s*(?:utf-8|"utf-8"))?$/i.test(contentType)
      || !['identity', null].includes(request.headers.get('Content-Encoding'))) {
    throw new RequestError(415);
  }
  const length = request.headers.get('Content-Length');
  if (length !== null) {
    if (!/^\d+$/.test(length)) throw new RequestError(400);
    if (Number(length) > MAX_BODY_BYTES) throw new RequestError(413);
  }
  const bytes = new Uint8Array(MAX_BODY_BYTES);
  let size = 0;
  const reader = request.body?.getReader();
  if (!reader) throw new RequestError(400);
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      if (size + value.byteLength > MAX_BODY_BYTES) {
        // Do not wait on an untrusted stream's cancellation implementation.
        void reader.cancel().catch(() => {});
        throw new RequestError(413);
      }
      bytes.set(value, size);
      size += value.byteLength;
    }
  } catch (error) {
    if (error instanceof RequestError) throw error;
    throw new RequestError(400);
  } finally {
    reader.releaseLock();
  }
  let event;
  try {
    const text = new TextDecoder('utf-8', { fatal: true }).decode(bytes.subarray(0, size));
    event = JSON.parse(text);
    // JSON.parse silently keeps the last duplicate key. This protocol is flat;
    // scan real string tokens (including escaped names) and reject duplicates.
    const keys = new Set();
    for (const token of text.matchAll(/"(?:[^"\\]|\\.)*"/g)) {
      if (!/^\s*:/.test(text.slice(token.index + token[0].length))) continue;
      const key = JSON.parse(token[0]);
      if (keys.has(key)) throw new RequestError(400);
      keys.add(key);
    }
  } catch {
    throw new RequestError(400);
  }
  const fields = optedOut ? ['installation_id', 'sequence'] : ['installation_id', 'sequence', 'appearance'];
  if (!event || typeof event !== 'object' || Array.isArray(event)
      || Object.keys(event).length !== fields.length
      || !Object.keys(event).every(key => fields.includes(key))
      || typeof event.installation_id !== 'string' || event.installation_id.length !== 36
      || !UUID_V4.test(event.installation_id)
      || !Number.isSafeInteger(event.sequence) || event.sequence < 1
      || (!optedOut && !['classic', 'miuix'].includes(event.appearance))) {
    throw new RequestError(400);
  }
  return event;
}

const DASHBOARD_SCRIPT = String.raw`
(() => {
  const byId = id => document.getElementById(id);
  const button = byId('refresh');
  const status = byId('status');
  const counts = new Intl.NumberFormat('zh-CN');
  const percent = new Intl.NumberFormat('zh-CN', { style: 'percent', minimumFractionDigits: 1, maximumFractionDigits: 1 });
  const time = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  });
  let loading = false;
  let hasResult = false;
  function validStats(data) {
    if (!data || data.window_days !== 30
        || !['total', 'classic', 'miuix'].every(key => Number.isSafeInteger(data[key]) && data[key] >= 0)
        || data.total !== data.classic + data.miuix
        || typeof data.as_of !== 'string'
        || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/.test(data.as_of)) return false;
    const parsed = new Date(data.as_of);
    return Number.isFinite(parsed.getTime()) && parsed.toISOString() === data.as_of;
  }
  async function refreshStats() {
    if (loading) return;
    loading = true;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    status.textContent = '正在刷新…';
    try {
      const response = await fetch('/admin/api/stats', {
        headers: { Accept: 'application/json' }, cache: 'no-store', credentials: 'same-origin', redirect: 'error',
      });
      if (!response.ok) throw new Error('Unavailable');
      const data = await response.json();
      if (!validStats(data)) throw new Error('Invalid statistics');
      byId('total').textContent = counts.format(data.total);
      for (const name of ['classic', 'miuix']) {
        byId(name + '-count').textContent = counts.format(data[name]);
        byId(name + '-percent').textContent = percent.format(data.total === 0 ? 0 : data[name] / data.total);
      }
      byId('as-of').textContent = time.format(new Date(data.as_of));
      byId('as-of').setAttribute('datetime', data.as_of);
      hasResult = true;
      status.textContent = data.total === 0 ? '暂无有效上报。' : '已更新。';
    } catch {
      status.textContent = hasResult
        ? '刷新失败，当前为上次成功结果。请重新登录本页或稍后重试。'
        : '暂时无法获取统计。请重新登录本页或稍后重试。';
    } finally {
      loading = false;
      button.disabled = false;
      button.setAttribute('aria-busy', 'false');
    }
  }
  button.addEventListener('click', refreshStats);
  void refreshStats();
})();
`;

function dashboardResponse() {
  // The only dynamic HTML value is a server-generated cryptographic nonce.
  const nonce = Array.from(crypto.getRandomValues(new Uint8Array(16)), byte => byte.toString(16).padStart(2, '0')).join('');
  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>NGA 外观统计</title>
<style nonce="${nonce}">
:root{font-family:system-ui,-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;color:#18232f;background:#f5f7f9;color-scheme:light dark;--surface:#fff;--line:#e1e7ed;--muted:#5b6978;--accent:#176c57}
*{box-sizing:border-box}
body{margin:0;padding:48px 24px}
main{max-width:760px;margin:0 auto}
header{display:flex;align-items:center;justify-content:space-between;gap:20px;margin-bottom:30px}
.eyebrow{margin:0 0 8px;color:var(--accent);font-size:13px;font-weight:650}
h1{margin:0;font-size:29px;letter-spacing:-.5px;line-height:1.3}
.subtitle{color:var(--muted);font-size:14px;line-height:1.8;margin:12px 0 0}
button{font:inherit;font-size:14px;font-weight:650;white-space:nowrap;background:var(--accent);color:#fff;border:0;border-radius:12px;padding:12px 17px;cursor:pointer}
button:disabled{opacity:.6;cursor:wait}
button:focus-visible,a:focus-visible{outline:3px solid #59adff;outline-offset:4px}
.total,.appearance{background:var(--surface);border:1px solid var(--line);border-radius:18px}
.total{display:flex;align-items:center;justify-content:space-between;gap:20px;padding:25px 28px;margin-bottom:16px}
h2{margin:0;color:var(--muted);font-size:14px;font-weight:500}
.number{display:block;font-size:54px;font-weight:700;letter-spacing:-1px;line-height:1.2;margin-top:9px;font-variant-numeric:tabular-nums}
.badge{font-size:13px;border:1px solid var(--line);border-radius:30px;padding:8px 13px;white-space:nowrap;color:var(--muted)}
.grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}
.appearance{padding:25px 28px}
h3{font-size:17px;font-weight:650;margin:0 0 18px}
.detail{display:flex;justify-content:space-between;align-items:baseline;gap:12px;font-variant-numeric:tabular-nums}
.count{font-size:32px;font-weight:650;letter-spacing:-.5px}
.share{font-size:21px;font-weight:600;color:var(--accent)}
.labels{display:flex;justify-content:space-between;color:var(--muted);font-size:12px;margin-top:6px}
footer{margin-top:22px;color:var(--muted);font-size:13px;line-height:1.8}
footer p{margin:6px 0}
#status{min-height:24px;color:var(--accent)}
a{color:var(--accent);text-underline-offset:3px}
@media(max-width:500px){body{padding:28px 18px}header{align-items:flex-start;gap:12px}h1{font-size:25px}.grid{grid-template-columns:1fr}.total,.appearance{padding:22px}.number{font-size:46px}button{padding:11px 13px}.subtitle{max-width:230px}}
@media(prefers-color-scheme:dark){:root{background:#11181e;color:#e9eff4;--surface:#1b252d;--line:#34414b;--muted:#a8b7c3;--accent:#78d9b9}button{color:#10241d}}
</style>
</head>
<body>
<main>
<header>
<div><p class="eyebrow">匿名 · 活跃安装</p><h1>NGA 外观统计</h1><p class="subtitle">最近 30 天的有效上报，每个安装只计当前外观。</p></div>
<button id="refresh" type="button" aria-busy="false">刷新统计</button>
</header>
<section class="total" aria-labelledby="total-label">
<div><h2 id="total-label">有效安装总数</h2><strong id="total" class="number">—</strong></div><span class="badge">30 天滚动窗口</span>
</section>
<div class="grid">
<section class="appearance" aria-labelledby="classic-label"><h3 id="classic-label">经典</h3><div class="detail"><span id="classic-count" class="count">—</span><span id="classic-percent" class="share">—</span></div><div class="labels"><span>安装数</span><span>占比</span></div></section>
<section class="appearance" aria-labelledby="miuix-label"><h3 id="miuix-label">Miuix</h3><div class="detail"><span id="miuix-count" class="count">—</span><span id="miuix-percent" class="share">—</span></div><div class="labels"><span>安装数</span><span>占比</span></div></section>
</div>
<footer>
<p>统计截至：<time id="as-of">—</time>（北京时间）</p>
<p id="status" role="status" aria-live="polite">正在加载…</p>
<p>统计近 30 天成功上报的活跃安装，按最后生效外观分组，并非人数或全部用户。</p>
<p><a href="/admin">重新登录本页</a></p>
</footer>
</main>
<script nonce="${nonce}">${DASHBOARD_SCRIPT}</script>
</body>
</html>`;
  return response(html, 200, {
    'Content-Type': 'text/html; charset=utf-8',
    'Content-Security-Policy': `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'nonce-${nonce}'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'`,
    'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
  });
}

// No Cron Trigger is deployed. Authenticated dashboard reads perform the same
// indexed expiry cleanup; every aggregate still applies its own strict cutoff.
async function pruneExpired(env, now) {
  const result = await env.DB.prepare('DELETE FROM installations WHERE last_seen < ?')
    .bind(now - WINDOW_MS).run();
  if (result?.success !== true) throw new RequestError(503);
}

export default {
  async fetch(request, env, ctx) {
    try {
      const path = new URL(request.url).pathname;
      if (path === '/admin' || path.startsWith('/admin/')) {
        // Only the official runtime object is trusted, never caller-supplied headers.
        if (!ctx?.access) return errorResponse(403);
        if (path === '/admin' || path === '/admin/') {
          if (request.method !== 'GET') return errorResponse(405, { Allow: 'GET' });
          requireBindings(env);
          return dashboardResponse();
        }
        if (path === '/admin/api/stats') {
          if (request.method !== 'GET') return errorResponse(405, { Allow: 'GET' });
          requireBindings(env);
          const now = Date.now();
          await pruneExpired(env, now);
          const counts = await env.DB.prepare(STATS_SQL).bind(now - WINDOW_MS).first();
          if (!validCounts(counts)) throw new RequestError(503);
          return jsonResponse({
            window_days: WINDOW_DAYS, as_of: new Date(now).toISOString(),
            total: counts.total, classic: counts.classic, miuix: counts.miuix,
          });
        }
        return errorResponse(404);
      }
      if (path === '/') {
        if (request.method !== 'GET') return errorResponse(405, { Allow: 'GET' });
        return response(null, 302, { Location: '/admin' });
      }
      if (path === '/healthz') {
        if (request.method !== 'GET') return errorResponse(405, { Allow: 'GET' });
        requireBindings(env);
        return response('healthy', 200, { 'Content-Type': 'text/plain; charset=utf-8' });
      }
      if (!['/v1/appearance', '/v1/opt-out'].includes(path)) return errorResponse(404);
      if (request.method !== 'POST') return errorResponse(405, { Allow: 'POST' });
      const optedOut = path === '/v1/opt-out';
      const event = await readEvent(request, optedOut);
      requireBindings(env);
      // Approximate per-location global budget, before HMAC and any D1 work.
      await useBudget(env.WRITE_LIMITER, 'all-writes');
      const idHash = await hashIdentity(event.installation_id, env.IDENTITY_SALT);
      await useBudget(env.INSTALL_LIMITER, idHash);
      const result = await env.DB.prepare(UPSERT_SQL)
        .bind(idHash, optedOut ? null : event.appearance, event.sequence, Date.now(), optedOut ? 1 : 0).run();
      if (result?.success !== true) throw new RequestError(503);
      return response(null, 204);
    } catch (error) {
      // No request logging or error details: failures must not disclose identifiers.
      return errorResponse(error instanceof RequestError ? error.status : 503);
    }
  },
  async scheduled(_controller, env) {
    // Retain the tested handler, but deploy no Cron Trigger on this account.
    try {
      requireBindings(env);
      await pruneExpired(env, Date.now());
    } catch {
      throw new Error('Scheduled cleanup failed');
    }
  },
};
