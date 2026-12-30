const UPSERT_SQL = `
  INSERT INTO installations (
    id_hash, appearance, sequence, last_seen, opted_out,
    version_name, bottom_bar_style, tablet_mode, tablet_split, home_layout,
    predictive_back, auto_clear_cache, board_tabs, auto_check_updates, daily_history,
    ui_style, first_seen, navigation_style, first_profile
  ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  ON CONFLICT(id_hash) DO UPDATE SET
    appearance = excluded.appearance,
    sequence = excluded.sequence,
    last_seen = excluded.last_seen,
    opted_out = excluded.opted_out,
    version_name = excluded.version_name,
    bottom_bar_style = excluded.bottom_bar_style,
    tablet_mode = excluded.tablet_mode,
    tablet_split = excluded.tablet_split,
    home_layout = excluded.home_layout,
    predictive_back = excluded.predictive_back,
    auto_clear_cache = excluded.auto_clear_cache,
    board_tabs = excluded.board_tabs,
    auto_check_updates = excluded.auto_check_updates,
    ui_style = excluded.ui_style,
    navigation_style = excluded.navigation_style,
    first_seen = CASE WHEN excluded.opted_out = 1 THEN 0 ELSE installations.first_seen END,
    first_profile = CASE WHEN excluded.opted_out = 1 OR installations.first_seen < ? THEN NULL
      ELSE installations.first_profile END,
    daily_history = CASE WHEN excluded.opted_out = 1 THEN '{}'
      ELSE json_patch(COALESCE((SELECT json_group_object(key, json(value))
        FROM json_each(COALESCE(installations.daily_history, '{}')) WHERE key BETWEEN ? AND ?), '{}'),
        excluded.daily_history) END
  WHERE excluded.sequence > installations.sequence
`;

const WINDOW_DAYS = 30;
const DAY_MS = 86_400_000;
const WINDOW_MS = WINDOW_DAYS * DAY_MS;
const STATS_SQL = `
  SELECT COALESCE(ui_style, appearance) AS appearance, version_name,
    COALESCE(bottom_bar_style, navigation_style) AS bottom_bar_style,
    tablet_mode, tablet_split, home_layout,
    predictive_back, auto_clear_cache, board_tabs, auto_check_updates,
    COUNT(*) AS count, SUM(COUNT(*)) OVER () AS total, COUNT(*) OVER () AS groups
  FROM installations
  WHERE opted_out = 0 AND last_seen >= ?
  GROUP BY COALESCE(ui_style, appearance), version_name,
    COALESCE(bottom_bar_style, navigation_style), tablet_mode, tablet_split, home_layout,
    predictive_back, auto_clear_cache, board_tabs, auto_check_updates
`;

const FIRST_PROFILE_SQL = `
  WITH first_reports AS (
    SELECT date(first_seen / 1000, 'unixepoch', '+8 hours') AS day, first_profile
    FROM installations
    WHERE opted_out = 0 AND last_seen >= ? AND first_seen > 0 AND first_seen BETWEEN ? AND ?
  )
  SELECT day, first_profile, COUNT(*) AS count,
    SUM(COUNT(*)) OVER (PARTITION BY day) AS total,
    COUNT(*) OVER (PARTITION BY day) AS groups, COUNT(*) OVER () AS all_groups
  FROM first_reports
  GROUP BY day, first_profile
`;

// Extract before grouping so the current installation columns cannot shadow historical values.
const DAILY_STATS_SQL = `
  WITH samples AS (
    SELECT h.key AS day, json_extract(h.value, '$[0]') AS appearance,
      json_extract(h.value, '$[1]') AS version_name, json_extract(h.value, '$[2]') AS bottom_bar_style,
      json_extract(h.value, '$[3]') AS tablet_mode, json_extract(h.value, '$[4]') AS tablet_split,
      json_extract(h.value, '$[5]') AS home_layout, json_extract(h.value, '$[6]') AS predictive_back,
      json_extract(h.value, '$[7]') AS auto_clear_cache, json_extract(h.value, '$[8]') AS board_tabs,
      json_extract(h.value, '$[9]') AS auto_check_updates, json_array_length(h.value) AS fields
    FROM installations AS i JOIN json_each(i.daily_history) AS h
    WHERE i.opted_out = 0 AND i.last_seen >= ? AND h.key BETWEEN ? AND ?
  )
  SELECT day, appearance, version_name, bottom_bar_style, tablet_mode, tablet_split, home_layout,
    predictive_back, auto_clear_cache, board_tabs, auto_check_updates,
    MIN(fields) AS min_fields, MAX(fields) AS max_fields, COUNT(*) AS count,
    SUM(COUNT(*)) OVER (PARTITION BY day) AS total, COUNT(*) OVER (PARTITION BY day) AS groups,
    COUNT(*) OVER () AS all_groups
  FROM samples
  GROUP BY day, appearance, version_name, bottom_bar_style, tablet_mode, tablet_split, home_layout,
    predictive_back, auto_clear_cache, board_tabs, auto_check_updates
`;

const NEW_INSTALL_STATS_SQL = `
  SELECT date(first_seen / 1000, 'unixepoch', '+8 hours') AS day,
    COUNT(*) AS count, SUM(COUNT(*)) OVER () AS total, COUNT(*) OVER () AS groups
  FROM installations
  WHERE opted_out = 0 AND last_seen >= ? AND first_seen > 0 AND first_seen >= ? AND first_seen <= ?
  GROUP BY day
`;

function newInstallAggregate(result, dates, total) {
  if (result?.success !== true || !Array.isArray(result.results)) throw new RequestError(503);
  const values = new Map(dates.map(date => [date, 0]));
  const seen = new Set();
  let sum = 0;
  const declaredTotal = result.results[0]?.total ?? 0;
  for (const row of result.results) {
    if (!row || !values.has(row.day) || seen.has(row.day)
        || !Number.isSafeInteger(row.count) || row.count <= 0
        || !Number.isSafeInteger(row.groups) || row.groups !== result.results.length
        || !Number.isSafeInteger(row.total) || row.total !== declaredTotal) throw new RequestError(503);
    seen.add(row.day);
    values.set(row.day, row.count);
    sum += row.count;
    if (!Number.isSafeInteger(sum)) throw new RequestError(503);
  }
  if (sum !== declaredTotal || sum > total) throw new RequestError(503);
  return [...values].map(([date, count]) => ({ date, count }));
}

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

function validCounts(counts, unknownAppearance = false) {
  const keys = ['classic', 'expressive', 'miuix'];
  if (unknownAppearance) keys.push('appearance_unknown');
  return counts && ['total', ...keys].every(name => Number.isSafeInteger(counts[name]) && counts[name] >= 0)
    && counts.total === keys.reduce((sum, key) => sum + counts[key], 0);
}

const BASE_DETAIL_KEYS = ['version', 'bottom_bar', 'tablet_mode', 'tablet_split', 'home_layout'];
const DAILY_KEYS = ['predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates'];
const DETAIL_KEYS = [...BASE_DETAIL_KEYS, ...DAILY_KEYS];
const DIMENSION_VALUES = {
  bottom_bar: ['classic', 'floating', 'os4', 'liquid', 'not_applicable'],
  tablet_mode: ['phone', 'tablet'],
  tablet_split: ['enabled', 'disabled', 'not_applicable'],
  home_layout: ['fill', 'compact', 'not_applicable'],
  predictive_back: ['enabled', 'disabled'],
  auto_clear_cache: ['0', '50', '100', '200'],
  board_tabs: ['enabled', 'disabled'],
  auto_check_updates: ['enabled', 'disabled'],
};

function validVersion(value) {
  // Absolute ASCII validation, including rejection of a trailing newline.
  return typeof value === 'string' && value.length >= 1 && value.length <= 64
    && !/[^A-Za-z0-9._+-]/.test(value);
}

function validDetails(details, appearance) {
  if (!details || typeof details !== 'object' || Array.isArray(details)) return false;
  const keys = Object.keys(details).length === BASE_DETAIL_KEYS.length ? BASE_DETAIL_KEYS : DETAIL_KEYS;
  if (Object.keys(details).length !== keys.length || !keys.every(key => Object.hasOwn(details, key))
      || !validVersion(details.version)
      || !keys.slice(1).every(key => DIMENSION_VALUES[key].includes(details[key]))) return false;
  if (appearance !== 'miuix' ? details.bottom_bar !== 'not_applicable'
    : !['classic', 'floating', 'os4', 'liquid'].includes(details.bottom_bar)) return false;
  return details.tablet_mode === 'phone'
    ? details.tablet_split === 'not_applicable' && details.home_layout === 'not_applicable'
    : ['enabled', 'disabled'].includes(details.tablet_split) && ['fill', 'compact'].includes(details.home_layout);
}

const DIMENSION_COLUMNS = {
  versions: 'version_name', bottom_bar: 'bottom_bar_style', tablet_mode: 'tablet_mode',
  tablet_split: 'tablet_split', home_layout: 'home_layout', predictive_back: 'predictive_back',
  auto_clear_cache: 'auto_clear_cache', board_tabs: 'board_tabs', auto_check_updates: 'auto_check_updates',
};

function aggregateStats(result, includeUnknownAppearance = false) {
  if (result?.success !== true || !Array.isArray(result.results)) throw new RequestError(503);
  const rows = result.results;
  const counts = { total: 0, classic: 0, expressive: 0, miuix: 0 };
  if (includeUnknownAppearance) counts.appearance_unknown = 0;
  const dimensions = new Map(Object.keys(DIMENSION_COLUMNS).map(name => [name,
    new Map([...(DIMENSION_VALUES[name] ?? []).map(key => [key, 0]), [null, 0]]),
  ]));
  const seen = new Set();
  const declaredTotal = rows[0]?.total ?? 0;
  for (const row of rows) {
    if (!row || (!['classic', 'expressive', 'miuix'].includes(row.appearance)
          && !(includeUnknownAppearance && row.appearance === null))
        || !Number.isSafeInteger(row.count) || row.count <= 0
        || !Number.isSafeInteger(row.total) || row.total <= 0 || row.total !== declaredTotal
        || !Number.isSafeInteger(row.groups) || row.groups <= 0 || row.groups !== rows.length) throw new RequestError(503);
    const values = Object.values(DIMENSION_COLUMNS).map(column => row[column]);
    const legacy = DAILY_KEYS.every(key => row[key] === null);
    const keys = legacy ? BASE_DETAIL_KEYS : DETAIL_KEYS;
    if (!values.every(value => value === null) && !validDetails(
      Object.fromEntries(keys.map((key, i) => [key, values[i]])), row.appearance,
    )) throw new RequestError(503);
    const groupKey = JSON.stringify([row.appearance, ...values]);
    if (seen.has(groupKey)) throw new RequestError(503);
    seen.add(groupKey);
    counts.total += row.count;
    counts[row.appearance ?? 'appearance_unknown'] += row.count;
    if (!Number.isSafeInteger(counts.total)) throw new RequestError(503);
    for (const [name, column] of Object.entries(DIMENSION_COLUMNS)) {
      const buckets = dimensions.get(name);
      const key = row[column];
      buckets.set(key, (buckets.get(key) ?? 0) + row.count);
    }
  }
  // The window totals/counts are from this same SQL snapshot. Missing groups,
  // provider truncation or unsafe sums fail closed, never return a top-N sample.
  if (counts.total !== declaredTotal || !validCounts(counts, includeUnknownAppearance)) throw new RequestError(503);
  for (const [name, buckets] of dimensions) {
    let sum = 0;
    for (const count of buckets.values()) {
      if (!Number.isSafeInteger(count) || count < 0) throw new RequestError(503);
      sum += count;
      if (!Number.isSafeInteger(sum)) throw new RequestError(503);
    }
    if (sum !== counts.total) throw new RequestError(503);
    const entries = [...buckets];
    if (name === 'versions') entries.sort(([a], [b]) => a === b ? 0 : a === null ? 1 : b === null ? -1 : a < b ? -1 : 1);
    counts[name] = entries.map(([key, count]) => ({ key, count }));
  }
  return counts;
}

// Server receipt time defines the Beijing day. Never depend on the host locale or client clock.
function beijingDay(epoch) {
  return new Date(epoch + 8 * 3600000).toISOString().slice(0, 10);
}

function beijingMidnight(day) {
  return Date.parse(day + 'T00:00:00+08:00');
}

function dailyAggregate(result, dates) {
  if (result?.success !== true || !Array.isArray(result.results)) throw new RequestError(503);
  const groups = new Map(dates.map(date => [date, []]));
  for (const row of result.results) {
    // all_groups covers the entire query. A truncated response can omit a day in full.
    if (!row || !groups.has(row.day) || row.all_groups !== result.results.length
        || row.min_fields !== 10 || row.max_fields !== 10) throw new RequestError(503);
    groups.get(row.day).push(row);
  }
  return dates.map(date => {
    const rows = groups.get(date);
    if (!rows.length) return { date, observed: false };
    return { date, observed: true, ...aggregateStats({ success: true, results: rows }) };
  });
}

function firstProfileAggregate(result, installDays) {
  if (result?.success !== true || !Array.isArray(result.results)) throw new RequestError(503);
  const groups = new Map(installDays.map(({date}) => [date, []]));
  for (const row of result.results) {
    if (!row || !groups.has(row.day) || row.all_groups !== result.results.length) throw new RequestError(503);
    const profile = row.first_profile === null ? Array(10).fill(null) : JSON.parse(row.first_profile);
    if (!Array.isArray(profile) || profile.length !== 10 || (row.first_profile !== null && profile[0] === null)) {
      throw new RequestError(503);
    }
    const columns = Object.fromEntries(Object.values(DIMENSION_COLUMNS).map((column, index) => [column, profile[index + 1]]));
    groups.get(row.day).push({ ...columns, appearance: profile[0], count: row.count, total: row.total, groups: row.groups });
  }
  return installDays.map(({date, count}) => {
    const summary = aggregateStats({ success: true, results: groups.get(date) }, true);
    if (summary.total !== count) throw new RequestError(503);
    return { date, observed: true, ...summary };
  });
}

function combineFirstProfiles(rows, names) {
  const summary = {};
  for (const key of ['total', 'classic', 'expressive', 'miuix', 'appearance_unknown']) {
    summary[key] = rows.reduce((sum, row) => sum + row[key], 0);
  }
  for (const name of names) {
    const buckets = new Map();
    for (const row of rows) for (const {key, count} of row[name]) {
      buckets.set(key, (buckets.get(key) ?? 0) + count);
    }
    const entries = [...buckets];
    if (name === 'versions') entries.sort(([a], [b]) => a === b ? 0 : a === null ? 1 : b === null ? -1 : a < b ? -1 : 1);
    summary[name] = entries.map(([key, count]) => ({ key, count }));
  }
  return summary;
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
    // JSON.parse silently keeps the last duplicate key. The exact root/details
    // schemas have disjoint keys; reject duplicate real tokens, even escaped names.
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
  const hasDetails = !optedOut && event && typeof event === 'object' && Object.hasOwn(event, 'details');
  const fields = optedOut ? ['installation_id', 'sequence']
    : ['installation_id', 'sequence', 'appearance', ...(hasDetails ? ['details'] : [])];
  if (!event || typeof event !== 'object' || Array.isArray(event)
      || Object.keys(event).length !== fields.length
      || !Object.keys(event).every(key => fields.includes(key))
      || typeof event.installation_id !== 'string' || event.installation_id.length !== 36
      || !UUID_V4.test(event.installation_id)
      || !Number.isSafeInteger(event.sequence) || event.sequence < 1
      || (!optedOut && !['classic', 'expressive', 'miuix'].includes(event.appearance))
      || (hasDetails && !validDetails(event.details, event.appearance))) {
    throw new RequestError(400);
  }
  return event;
}

const APPEARANCE_LABELS = {classic: '经典', expressive: 'Expressive', miuix: 'Miuix', appearance_unknown: '未知'};
const DASHBOARD_GROUPS = {
  device: {title: '设备与布局', metrics: ['tablet_mode', 'tablet_split', 'home_layout']},
  preferences: {title: '功能设置', metrics: ['predictive_back', 'auto_clear_cache', 'board_tabs', 'auto_check_updates']},
};

const DASHBOARD_SCRIPT = String.raw`
(() => {
  const byId = id => document.getElementById(id);
  const button = byId('refresh');
  const status = byId('status');
  const counts = new Intl.NumberFormat('zh-CN');
  const validVersion = ${validVersion.toString()};
  const validCounts = ${validCounts.toString()};
  const combineFirstProfiles = ${combineFirstProfiles.toString()};
  const dimensionValues = ${JSON.stringify(DIMENSION_VALUES)};
  const dimensionNames = ['versions', ...Object.keys(dimensionValues)];
  const toggle = {enabled: '开启', disabled: '关闭'};
  const dimensionLabels = {
    predictive_back: toggle, board_tabs: {enabled: '显示', disabled: '隐藏'}, auto_check_updates: toggle,
    auto_clear_cache: {'0':'不清除', '50':'50 MB', '100':'100 MB', '200':'200 MB'},
    bottom_bar: { classic: '常规', floating: '悬浮', os4: 'OS4', liquid: '液态玻璃', not_applicable: '不适用（非 Miuix 外观）' },
    tablet_mode: { phone: '手机', tablet: '平板' },
    tablet_split: { enabled: '启用', disabled: '关闭', not_applicable: '不适用（手机模式）' },
    home_layout: { fill: '铺满', compact: '紧凑', not_applicable: '不适用（手机模式）' },
  };
  const percent = new Intl.NumberFormat('zh-CN', { style: 'percent', minimumFractionDigits: 1, maximumFractionDigits: 1 });
  const time = new Intl.DateTimeFormat('zh-CN', {
    timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  });
  let loading = false;
  let hasResult = false;
  let statsData = null;
  const chartNames = ['total', 'appearance', ...dimensionNames];
  const metricGroups = ${JSON.stringify(DASHBOARD_GROUPS)};
  const visibleMetrics = new Set(chartNames);
  for (const {metrics} of Object.values(metricGroups)) {
    for (const name of metrics.slice(1)) visibleMetrics.delete(name);
  }
  const appearanceLabels = ${JSON.stringify(APPEARANCE_LABELS)};
  let newSummaries;
  function validDistribution(entries, allowed, total) {
    if (!Array.isArray(entries) || entries.length === 0) return false;
    let sum = 0;
    const seen = new Set();
    for (const entry of entries) {
      if (!entry || typeof entry !== 'object' || Array.isArray(entry)
          || Object.keys(entry).length !== 2 || !Object.hasOwn(entry, 'key') || !Object.hasOwn(entry, 'count')
          || !Number.isSafeInteger(entry.count) || entry.count < 0 || seen.has(entry.key)
          || (entry.key !== null && (allowed ? !allowed.includes(entry.key) : !validVersion(entry.key)))) return false;
      seen.add(entry.key);
      sum += entry.count;
      if (!Number.isSafeInteger(sum)) return false;
    }
    return sum === total && seen.has(null)
      && (!allowed || (seen.size === allowed.length + 1 && allowed.every(key => seen.has(key))));
  }
  function distributionFragment(name, entries, total) {
    const fragment = document.createDocumentFragment();
    for (const { key, count } of entries) {
      const row = document.createElement('tr');
      const label = document.createElement('th');
      label.setAttribute('scope', 'row');
      label.textContent = key === null ? '未知（未上报）' : name === 'versions' ? key : dimensionLabels[name][key];
      const number = document.createElement('td');
      number.textContent = counts.format(count);
      const share = document.createElement('td');
      share.textContent = percent.format(total === 0 ? 0 : count / total);
      row.append(label, number, share);
      fragment.append(row);
    }
    return fragment;
  }
  function renderAppearance(data, isNew) {
    const unknown = byId('appearance-unknown');
    unknown.hidden = !isNew;
    for (const name of Object.keys(appearanceLabels)) {
      const value = data[name] ?? 0;
      byId(name + '-count').textContent = counts.format(value);
      byId(name + '-percent').textContent = percent.format(data.total === 0 ? 0 : value / data.total);
    }
  }
  function validCohort(summary, isNew = false) {
    return validCounts(summary, isNew)
      && dimensionNames.every(name => validDistribution(summary[name], dimensionValues[name] ?? null, summary.total));
  }
  function validStats(data) {
    if (!data || data.window_days !== 30 || !validCohort(data)
        || typeof data.as_of !== 'string'
        || !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$/.test(data.as_of)) return false;
    const parsed = new Date(data.as_of);
    return Number.isFinite(parsed.getTime()) && parsed.toISOString() === data.as_of;
  }
  function validHistory(data) {
    if (data.time_zone !== 'Asia/Shanghai' || data.history_days !== 30
        || data.daily_new_install_window_days !== 30
        || ![data.daily_new_installs, data.daily_new_profiles, data.daily].every(rows => Array.isArray(rows) && rows.length === 30)) return false;
    let newTotal = 0;
    const last = Date.parse(data.as_of) + 8 * 3600000;
    for (const [i, row] of data.daily_new_installs.entries()) {
      const date = new Date(last - (29 - i) * 86400000).toISOString().slice(0, 10);
      if (!row || Object.keys(row).length !== 2 || row.date !== date
          || !Number.isSafeInteger(row.count) || row.count < 0) return false;
      newTotal += row.count;
      if (!Number.isSafeInteger(newTotal) || newTotal > data.total) return false;
      const fresh = data.daily_new_profiles[i];
      if (fresh?.date !== date || fresh.observed !== true || fresh.total !== row.count || !validCohort(fresh, true)) return false;
      const stock = data.daily[i];
      if (stock?.date !== date) return false;
      if (stock.observed === false) {
        if (Object.keys(stock).length !== 2) return false;
      } else if (stock.observed !== true || stock.total <= 0 || stock.total > data.total || !validCohort(stock)) return false;
    }
    return true;
  }

  function seriesFor(name, rows, isNew) {
    if (name === 'total') return [{
      label: isNew ? '新增安装（首次上报）' : '活跃安装',
      points: rows.map(row => row.observed ? row.total : null),
    }];
    if (name === 'appearance') return Object.entries(appearanceLabels)
      .filter(([key]) => isNew || key !== 'appearance_unknown').map(([key, label]) => ({
        label, points: rows.map(row => row.observed ? row[key] : null), unknown: key === 'appearance_unknown',
      }));
    const values = rows.map(row => row.observed ? new Map(row[name].map(b => [b.key, b.count])) : null);
    const keys = name === 'versions'
      ? [...new Set(values.flatMap(map => map ? [...map.keys()] : []))].filter(k => k !== null).sort()
      : dimensionValues[name];
    return [...keys, null].map(key => ({
      label: key === null ? '未知' : name === 'versions' ? key : dimensionLabels[name][key],
      points: values.map(map => map ? map.get(key) ?? 0 : null),
      unknown: key === null,
    }));
  }

  const palette = ['#16856c', '#5375c6', '#cc802b', '#b9517b', '#8460bf', '#25849b', '#a5573a'];
  const colorFor = (series, i) => series.unknown ? '#8d9bad' : palette[i] ?? 'hsl(' + (i * 137.508 % 360) + ' 50% 48%)';
  function drawChart(name, rows, series, chartKind, selected) {
    const canvas = byId(name + '-chart');
    const row = rows[selected];
    const legend = document.createDocumentFragment();
    const details = [];
    series.forEach((item, i) => {
      const entry = document.createElement('span');
      const dot = document.createElement('i');
      if (dot.style) dot.style.backgroundColor = colorFor(item, i);
      const label = document.createElement('span');
      label.textContent = item.label;
      entry.append(dot, label);
      legend.append(entry);
      if (row.observed) details.push(item.label + ' ' + counts.format(item.points[selected]));
    });
    byId(name + '-legend').replaceChildren(legend);
    const message = row.date + ' · ' + (row.observed ? details.join(' · ') : '暂无数据');
    byId(name + '-readout').textContent = message;
    canvas.setAttribute('aria-valuemax', String(rows.length));
    canvas.setAttribute('aria-valuenow', String(selected + 1));
    canvas.setAttribute('aria-valuetext', message);
    const ctx = canvas.getContext?.('2d');
    if (!ctx) return;
    const width = canvas.clientWidth || 300;
    const height = 190;
    const scale = Math.min(globalThis.devicePixelRatio || 1, 3);
    canvas.width = Math.round(width * scale);
    canvas.height = Math.round(height * scale);
    ctx.scale(scale, scale);
    ctx.font = '11px system-ui';
    const dark = globalThis.matchMedia?.('(prefers-color-scheme: dark)').matches;
    const ink = dark ? '#b6c3d0' : '#536477';
    const peak = Math.max(1, ...rows.map(day => day.total ?? 0));
    const unit = Math.max(1, Math.ceil(peak / 4));
    const ticks = Math.ceil(peak / unit);
    const ceiling = ticks * unit;
    const left = Math.max(28, ctx.measureText(counts.format(ceiling)).width + 8);
    const step = (width - left - 18) / rows.length;
    const x = i => left + step * (i + 0.5);
    const y = v => 160 - (v / ceiling) * 144;
    ctx.fillStyle = dark ? '#324a49' : '#e6f3ee';
    ctx.fillRect(left + selected * step, 10, step, 150);
    ctx.fillStyle = ink;
    ctx.strokeStyle = dark ? '#384857' : '#e1e7ed';
    ctx.textAlign = 'right';
    for (let i = 0; i <= ticks; i++) {
      const pos = y(unit * i);
      ctx.beginPath(); ctx.moveTo(left, pos); ctx.lineTo(width - 18, pos); ctx.stroke();
      ctx.fillText(counts.format(unit * i), left - 6, pos + 4);
    }
    const labelCount = Math.min(rows.length, Math.max(2, Math.floor((width - left) / 46)));
    ctx.textAlign = 'center';
    for (let j = 0; j < labelCount; j++) {
      const i = Math.round(j * (rows.length - 1) / (labelCount - 1));
      ctx.fillText(rows[i].date.slice(5).replace('-', '/'), x(i), height - 8);
    }
    // Position by day, including gaps. More versions add layers, never narrower bars.
    const stack = rows.map(() => 0);
    const barWidth = Math.max(1, Math.min(36, step * 0.68));
    series.forEach((item, n) => {
      if (!item.points.some(value => value > 0)) return;
      ctx.fillStyle = ctx.strokeStyle = colorFor(item, n);
      if (chartKind === 'bar') {
        item.points.forEach((value, i) => {
          if (!value) return;
          const bottom = y(stack[i]);
          stack[i] += value;
          const top = y(stack[i]);
          ctx.fillRect(x(i) - barWidth / 2, top, barWidth, bottom - top);
        });
        return;
      }
      ctx.lineWidth = 2;
      ctx.beginPath();
      item.points.forEach((value, i) => {
        if (value === null) return;
        if (!i || item.points[i - 1] === null) ctx.moveTo(x(i), y(value));
        else ctx.lineTo(x(i), y(value));
      });
      ctx.stroke();
      item.points.forEach((value, i) => {
        if (value === null) return;
        ctx.beginPath(); ctx.arc(x(i), y(value), i === selected ? 3.6 : 2.2, 0, 2 * Math.PI); ctx.fill();
      });
    });
    return { left, step };
  }

  // Shared data, independent view state. Keep the calendar date when the window changes.
  function createChart(name) {
    const canvas = byId(name + '-chart');
    const range = byId(name + '-range');
    let days = 7;
    let kind = 'bar';
    let cohort = 'stock';
    let renderedSummary;
    let chosenDate = null;
    let bounds;
    let rows = [];
    let selected = 0;

    function render() {
      for (const n of [7, 30]) byId(name + '-days-' + n).setAttribute('aria-pressed', String(n === days));
      for (const mode of ['bar', 'line']) byId(name + '-chart-' + mode).setAttribute('aria-pressed', String(mode === kind));
      for (const mode of ['stock', 'new']) byId(name + '-cohort-' + mode).setAttribute('aria-pressed', String(mode === cohort));
      if (!statsData) return;
      const isNew = cohort === 'new';
      const summary = isNew ? newSummaries[days] : statsData;
      if (renderedSummary !== summary) {
        if (name === 'appearance') renderAppearance(summary, isNew);
        else if (name !== 'total') byId(name + '-rows').replaceChildren(distributionFragment(name, summary[name], summary.total));
        renderedSummary = summary;
      }
      if (!visibleMetrics.has(name)) return;
      byId(name + '-basis').textContent = isNew
        ? '近 ' + days + ' 天新增 · 首次上报配置' : '近 30 天存量 · 最新上报配置';
      rows = (isNew ? statsData.daily_new_profiles : statsData.daily).slice(-days);
      selected = rows.findIndex(row => row.date === chosenDate);
      if (selected < 0) {
        selected = rows.length - 1;
        chosenDate = null;
      }
      range.textContent = rows[0].date + ' 至 ' + rows.at(-1).date;
      bounds = drawChart(name, rows, seriesFor(name, rows, isNew), kind, selected);
    }

    function selectDay(index) {
      if (!rows.length) return;
      const i = Math.max(0, Math.min(rows.length - 1, index));
      if (i === selected) return;
      chosenDate = i === rows.length - 1 ? null : rows[i].date;
      render();
    }

    for (const n of [7, 30]) byId(name + '-days-' + n).addEventListener('click', () => {
      if (days === n) return;
      days = n;
      render();
    });
    for (const mode of ['bar', 'line']) byId(name + '-chart-' + mode).addEventListener('click', () => {
      if (kind === mode) return;
      kind = mode;
      render();
    });
    for (const mode of ['stock', 'new']) byId(name + '-cohort-' + mode).addEventListener('click', () => {
      if (cohort === mode) return;
      cohort = mode;
      render();
    });
    canvas.addEventListener('pointerdown', event => {
      if (!bounds) return;
      const pixel = event.clientX - canvas.getBoundingClientRect().left;
      selectDay(Math.floor((pixel - bounds.left) / bounds.step));
    });
    canvas.addEventListener('keydown', event => {
      if (!rows.length || !['Home', 'End', 'ArrowLeft', 'ArrowRight'].includes(event.key)) return;
      event.preventDefault();
      selectDay(event.key === 'Home' ? 0 : event.key === 'End' ? rows.length - 1
        : selected + (event.key === 'ArrowLeft' ? -1 : 1));
    });
    render();
    return render;
  }
  const chartRenderers = new Map(chartNames.map(name => [name, createChart(name)]));
  function renderCharts() {
    for (const render of chartRenderers.values()) render();
  }
  for (const [group, {metrics}] of Object.entries(metricGroups)) {
    byId(group + '-metric').addEventListener('change', ({currentTarget: {value}}) => {
      if (!metrics.includes(value)) return;
      for (const name of metrics) {
        byId(name + '-panel').hidden = name !== value;
        if (name === value) visibleMetrics.add(name);
        else visibleMetrics.delete(name);
      }
      chartRenderers.get(value)();
    });
  }
  globalThis.addEventListener?.('resize', renderCharts);
  globalThis.matchMedia?.('(prefers-color-scheme: dark)').addEventListener?.('change', renderCharts);

  async function refreshStats() {
    if (loading) return;
    loading = true;
    button.disabled = true;
    button.setAttribute('aria-busy', 'true');
    status.textContent = '正在刷新…';
    try {
      const response = await fetch('/admin/api/stats?days=30', {
        headers: { Accept: 'application/json' }, cache: 'no-store', credentials: 'same-origin', redirect: 'error',
      });
      if (!response.ok) throw new Error('Unavailable');
      const data = await response.json();
      if (!validStats(data) || !validHistory(data)) throw new Error('Invalid statistics');
      newSummaries = Object.fromEntries([7, 30].map(days => [days, combineFirstProfiles(data.daily_new_profiles.slice(-days), dimensionNames)]));
      statsData = data;
      byId('total').textContent = counts.format(data.total);
      byId('new_installs-count').textContent = counts.format(data.daily_new_installs.at(-1).count);
      byId('as-of').textContent = time.format(new Date(data.as_of));
      byId('as-of').setAttribute('datetime', data.as_of);
      renderCharts();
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
  // HTML contains only fixed dimension labels and a server-generated nonce.
  // Version names arrive through JSON and are rendered exclusively as text.
  const chartLabels = {
    total: '安装趋势', appearance: '外观', versions: '应用版本', bottom_bar: '底栏样式',
    tablet_mode: '平板模式', tablet_split: '平板分栏', home_layout: '首页布局',
    predictive_back: '预测返回手势', auto_clear_cache: '自动清除缓存',
    board_tabs: '板块栏显示', auto_check_updates: '自动检查更新',
  };
  const chart = name => `
    <div class="chart-card">
      <div class="chart-head">
        <div class="chart-caption"><strong>每日趋势</strong><span id="${name}-range" class="range"></span>
          <span id="${name}-basis" class="range"></span></div>
        <div class="controls">
          <div class="switch-row" role="group" aria-label="${chartLabels[name]}统计口径">
            <span>口径</span>
            <button id="${name}-cohort-stock" type="button" aria-controls="${name}-chart" aria-pressed="true">存量</button>
            <button id="${name}-cohort-new" type="button" aria-controls="${name}-chart" aria-pressed="false">新增</button>
          </div>
          <div class="switch-row" role="group" aria-label="${chartLabels[name]}时间范围">
            <span>时间</span>
            <button id="${name}-days-7" type="button" aria-controls="${name}-chart" aria-label="七天内" aria-pressed="true">七天</button>
            <button id="${name}-days-30" type="button" aria-controls="${name}-chart" aria-label="三十天内" aria-pressed="false">三十天</button>
          </div>
          <div class="switch-row" role="group" aria-label="${chartLabels[name]}图表类型">
            <span>图表</span>
            <button id="${name}-chart-bar" type="button" aria-controls="${name}-chart" aria-pressed="true">柱状图</button>
            <button id="${name}-chart-line" type="button" aria-controls="${name}-chart" aria-pressed="false">线形图</button>
          </div>
        </div>
      </div>
      <div id="${name}-legend" class="legend"></div>
      <canvas id="${name}-chart" role="slider" tabindex="0" aria-valuemin="1" aria-label="${chartLabels[name]}按天统计" aria-describedby="${name}-readout"></canvas>
      <p id="${name}-readout" class="readout">暂无数据</p>
    </div>`;
  const metricBody = name => {
    const rows = name === 'appearance'
      ? Object.entries(APPEARANCE_LABELS).map(([key, label]) => `
        <tr${key === 'appearance_unknown' ? ' id="appearance-unknown" hidden' : ''}>
          <th scope="row">${label}</th><td id="${key}-count">—</td><td id="${key}-percent">—</td>
        </tr>`).join('')
      : '<tr><td colspan="3">正在加载…</td></tr>';
    return `<table aria-label="${chartLabels[name]}">
      <thead><tr><th scope="col">选项</th><th scope="col">安装数</th><th scope="col">占比</th></tr></thead>
      <tbody id="${name}-rows">${rows}</tbody>
    </table>${chart(name)}`;
  };
  const nonce = Array.from(crypto.getRandomValues(new Uint8Array(16)), byte => byte.toString(16).padStart(2, '0')).join('');
  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>NGA 统计</title>
<style nonce="${nonce}">
:root{font-family:system-ui,-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;color:#18232f;background:#f5f7f9;color-scheme:light dark;--surface:#fff;--line:#e1e7ed;--muted:#5b6978;--accent:#176c57;--track:#edf2f4;--on-accent:#fff}
*{box-sizing:border-box}
body{margin:0;padding:48px 24px}
main{max-width:920px;margin:0 auto}
header{display:flex;align-items:center;justify-content:space-between;gap:20px;margin-bottom:30px}
.eyebrow{margin:0 0 8px;color:var(--accent);font-size:13px;font-weight:650}
h1{margin:0;font-size:29px;letter-spacing:-.5px;line-height:1.3}
.subtitle{color:var(--muted);font-size:14px;line-height:1.8;margin:12px 0 0}
button{font:inherit;font-size:14px;font-weight:650;white-space:nowrap;background:var(--accent);color:var(--on-accent);border:0;border-radius:12px;padding:12px 17px;cursor:pointer}
button:disabled{opacity:.6;cursor:wait}
button:focus-visible,a:focus-visible{outline:3px solid #59adff;outline-offset:4px}
.metric{min-width:0;padding:22px 24px;background:var(--surface);border:1px solid var(--line);border-radius:18px}
.total,.appearance{margin-bottom:16px}
.total-summary{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
h2{margin:0;font-size:17px;font-weight:650}
.number{display:block;font-size:46px;font-weight:700;letter-spacing:-1px;line-height:1.2;margin-top:8px;font-variant-numeric:tabular-nums}
.badge{font-size:13px;border:1px solid var(--line);border-radius:30px;padding:8px 13px;white-space:nowrap;color:var(--muted)}
.grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}
h3{font-size:14px;font-weight:600;color:var(--muted);margin:0 0 6px}
.appearance h2,.dimension h2{margin-bottom:12px}
.metric-selection{display:flex;align-items:center;justify-content:space-between;gap:12px;font-size:14px;color:var(--muted);margin-bottom:12px}
.metric-selection select{font:inherit;font-weight:550;min-height:44px;max-width:80%;padding:6px 12px;border:1px solid var(--line);border-radius:9px;background:var(--surface);color:inherit}
.metric-selection select:focus-visible{outline:3px solid var(--accent);outline-offset:2px}
table{width:100%;border-collapse:collapse;table-layout:fixed;font-size:14px;font-variant-numeric:tabular-nums}
th,td{padding:10px 6px;overflow-wrap:anywhere;border-bottom:1px solid var(--line);text-align:right;vertical-align:top}
th:first-child{width:50%;text-align:left}
thead th{color:var(--muted);font-size:12px;font-weight:500}
tbody th{font-weight:500}
tbody td:last-child{color:var(--accent)}
tbody tr:last-child th,tbody tr:last-child td{border-bottom:0}
footer{margin-top:22px;color:var(--muted);font-size:13px;line-height:1.8}
footer p{margin:6px 0}
#status{min-height:24px;color:var(--accent)}
.chart-card{margin-top:18px;padding-top:16px;border-top:1px solid var(--line);container-type:inline-size}
.chart-head{display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap}
.chart-caption{display:flex;flex-direction:column;gap:5px;font-size:14px}
.range{font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums;white-space:nowrap}
.controls{display:grid;gap:7px;width:236px;max-width:100%}
.switch-row{display:grid;grid-template-columns:38px repeat(2,minmax(0,1fr));align-items:center;gap:4px;color:var(--muted);font-size:13px}
.switch-row button{padding:8px 6px;min-height:36px;border-radius:9px;background:var(--track);color:var(--muted);font-weight:550;font-size:13px}
.switch-row button[aria-pressed="true"]{background:var(--accent);color:var(--on-accent);font-weight:650}
.switch-row button:focus-visible{outline-offset:1px}
@media(hover:hover){.switch-row button:hover{box-shadow:inset 0 0 0 1px var(--accent)}}
@container (max-width:420px){.chart-caption{flex-direction:row;align-items:center;justify-content:space-between;flex-wrap:wrap;width:100%}.controls{width:100%}}
.legend{display:flex;flex-wrap:wrap;gap:6px 14px;color:var(--muted);font-size:12px;margin-top:16px}
.legend>span{display:inline-flex;gap:6px;align-items:center;min-width:0}
.legend i{width:9px;height:9px;border-radius:50%;flex:none}
.legend span,.readout{overflow-wrap:anywhere}
.chart-card canvas{display:block;width:100%;height:190px;cursor:crosshair;touch-action:pan-y;margin-top:5px}
.chart-card canvas:focus-visible{outline:2px solid var(--accent);outline-offset:3px}
.readout{min-height:20px;margin:5px 0 0;color:var(--accent);font-size:12px;line-height:1.8;font-variant-numeric:tabular-nums}
a{color:var(--accent);text-underline-offset:3px}
@media(max-width:760px){.grid{grid-template-columns:minmax(0,1fr)}}
@media(max-width:520px){body{padding:26px 14px}header{align-items:flex-start;gap:10px;margin-bottom:20px}h1{font-size:25px}.metric{padding:18px 15px}.number{font-size:40px}.badge{padding:6px 9px;font-size:12px}button{padding:11px 13px}.subtitle{font-size:13px}.switch-row button{min-height:44px}th:first-child{width:44%}th,td{padding-inline:4px}}
@media(prefers-color-scheme:dark){:root{background:#11181e;color:#e9eff4;--surface:#1b252d;--line:#34414b;--muted:#a8b7c3;--accent:#78d9b9;--track:#273640;--on-accent:#10241d}}
</style>
</head>
<body>
<main>
<header>
<div><p class="eyebrow">匿名 · 活跃安装</p><h1>NGA 统计</h1><p class="subtitle">汇总统计近 30 天的活跃安装。各项趋势按北京时间统计，可单独切换。</p></div>
<button id="refresh" type="button" aria-busy="false">刷新统计</button>
</header>
<section class="metric total" data-metric="total" aria-labelledby="total-label">
  <h2 id="total-label">安装概览</h2>
  <div class="total-summary">
    <div><h3>活跃安装存量 · 近 30 天</h3><strong id="total" class="number">—</strong></div>
    <div><h3>每日新增安装 · 今天</h3><strong id="new_installs-count" class="number">—</strong></div>
  </div>
  ${chart('total')}
</section>
<section class="metric appearance" data-metric="appearance" aria-labelledby="appearance-label">
  <h2 id="appearance-label">外观</h2>
  ${metricBody('appearance')}
</section>
<div class="grid dimensions">
${['versions', 'bottom_bar'].map(name => `<section class="metric dimension" data-metric="${name}" aria-labelledby="${name}-label">
  <h2 id="${name}-label">${chartLabels[name]}</h2>
  ${metricBody(name)}
</section>`).join('')}
${Object.entries(DASHBOARD_GROUPS).map(([group, {title, metrics}]) => `<section class="metric dimension" aria-labelledby="${group}-label">
  <h2 id="${group}-label">${title}</h2>
  <label class="metric-selection" for="${group}-metric">指标
    <select id="${group}-metric" aria-controls="${metrics.map(name => name + '-panel').join(' ')}">
      ${metrics.map(name => `<option value="${name}">${chartLabels[name]}</option>`).join('')}
    </select>
  </label>
  ${metrics.map((name, i) => `<div id="${name}-panel"${i ? ' hidden' : ''}>${metricBody(name)}</div>`).join('')}
</section>`).join('')}
</div>
<footer>
<p>统计截至：<time id="as-of">—</time>（北京时间）</p>
<p id="status" role="status" aria-live="polite">正在加载…</p>
<p>统计近 30 天成功上报的活跃安装，汇总按安装去重，日图仅统计当天上报的安装。缺报日期留空。点击图表或按左右键查看当天数值。</p>
<p>新增安装指首次成功上报的匿名安装，不是下载量。迁移前的安装不补造首次时间；图中零值表示没有记录到新增。撤回移除该安装计数，已清理的过期安装重新出现可能被再次计数。</p>
<p>所有占比以全部有效安装为分母，包含未知与不适用。旧版未上报的维度显示未知，不推测默认值。</p>
<p>底栏样式统计生效的样式配置；平板侧栏显示时，不代表正在显示底栏。平板分栏表示设置是否启用，并非当前方向正在分栏；首页布局为平板配置。</p>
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

// No Cron Trigger. Retain the rolling summary while removing expired calendar entries
// even from installations that have stopped sending reports. Only touch stale rows.
const TRIM_HISTORY_SQL = `
  UPDATE installations SET daily_history = CASE WHEN daily_history IS NOT NULL THEN (
    SELECT json_group_object(h.key, json(h.value)) FROM json_each(installations.daily_history) AS h
    WHERE h.key >= ?
  ) END,
  first_profile = CASE WHEN first_seen < ? THEN NULL ELSE first_profile END
  WHERE (daily_history IS NOT NULL AND EXISTS (
    SELECT 1 FROM json_each(installations.daily_history) AS h WHERE h.key < ?
  )) OR (first_profile IS NOT NULL AND first_seen < ?)
`;

const PRUNE_COOLDOWN_MS = 3_600_000;
let lastPruneAt = -Infinity;
let pruneInFlight = false;
let pruneEpoch = 0;

export function resetPruneState() {
  lastPruneAt = -Infinity;
  pruneInFlight = false;
  pruneEpoch += 1;
}

async function pruneExpired(env, now) {
  const result = await env.DB.prepare('DELETE FROM installations WHERE last_seen < ?')
    .bind(now - WINDOW_MS).run();
  if (result?.success !== true) throw new RequestError(503);
  const firstDay = beijingDay(now - (WINDOW_DAYS - 1) * DAY_MS);
  const midnight = beijingMidnight(firstDay);
  const trimmed = await env.DB.prepare(TRIM_HISTORY_SQL).bind(firstDay, midnight, firstDay, midnight).run();
  if (trimmed?.success !== true) throw new RequestError(503);
}

function schedulePruneExpired(env, ctx, now) {
  if (typeof ctx?.waitUntil !== 'function') return false;
  if (pruneInFlight || now - lastPruneAt < PRUNE_COOLDOWN_MS) return false;
  const previousPruneAt = lastPruneAt;
  const epoch = pruneEpoch;
  pruneInFlight = true;
  lastPruneAt = now;
  const task = Promise.resolve()
    .then(() => pruneExpired(env, now))
    .catch(() => {
      if (pruneEpoch === epoch) lastPruneAt = previousPruneAt;
    })
    .finally(() => {
      if (pruneEpoch === epoch) pruneInFlight = false;
    });
  ctx.waitUntil(task);
  return true;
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
          const params = new URL(request.url).searchParams.getAll('days');
          if (params.length > 1 || (params.length && !['7', '30'].includes(params[0]))) return errorResponse(400);
          const now = Date.now();
          const summary = env.DB.prepare(STATS_SQL).bind(now - WINDOW_MS);
          const days = params.length ? Number(params[0]) : WINDOW_DAYS;
          const dates = Array.from({ length: days }, (_, i) => beijingDay(now - (days - 1 - i) * DAY_MS));
          const firstDay = beijingMidnight(dates[0]);
          const firstProfiles = env.DB.prepare(FIRST_PROFILE_SQL).bind(now - WINDOW_MS, firstDay, now);
          const newInstalls = env.DB.prepare(NEW_INSTALL_STATS_SQL).bind(now - WINDOW_MS, firstDay, now);
          const statements = [summary, firstProfiles, newInstalls];
          if (params.length) statements.push(env.DB.prepare(DAILY_STATS_SQL).bind(now - WINDOW_MS, dates[0], dates.at(-1)));
          const results = await env.DB.batch(statements);
          if (!Array.isArray(results) || results.length !== statements.length) throw new RequestError(503);
          const stock = aggregateStats(results[0]);
          const newDays = newInstallAggregate(results[2], dates, stock.total);
          const newProfiles = firstProfileAggregate(results[1], newDays);
          const base = {
            window_days: WINDOW_DAYS, as_of: new Date(now).toISOString(), ...stock,
            cohorts: { stock, new: combineFirstProfiles(newProfiles, Object.keys(DIMENSION_COLUMNS)) },
            daily_new_install_window_days: days, daily_new_installs: newDays,
          };
          const body = !params.length ? base : {
            ...base, time_zone: 'Asia/Shanghai',
            history_days: days, daily: dailyAggregate(results[3], dates), daily_new_profiles: newProfiles,
          };
          schedulePruneExpired(env, ctx, now);
          return jsonResponse(body);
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
      // Store the entire day as an array. SQLite merge-patch replaces arrays atomically,
      // including values absent after a client downgrade. Never merge partial objects.
      const now = Date.now();
      const day = beijingDay(now);
      const oldestDay = beijingDay(now - (WINDOW_DAYS - 1) * DAY_MS);
      const appearance = optedOut ? null : event.appearance;
      const values = DETAIL_KEYS.map(key => event.details?.[key] ?? null);
      const profile = [appearance, ...values];
      const history = optedOut ? '{}' : JSON.stringify({ [day]: profile });
      const liquid = values[1] === 'liquid';
      if (liquid) values[1] = null; // The original checked column does not know this style.
      const result = await env.DB.prepare(UPSERT_SQL)
        .bind(idHash, appearance === 'expressive' ? 'classic' : appearance, event.sequence, now, Number(optedOut),
          ...values, history, appearance, optedOut ? 0 : now, liquid ? 'liquid' : null,
          optedOut ? null : JSON.stringify(profile), beijingMidnight(oldestDay), oldestDay, day).run();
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
