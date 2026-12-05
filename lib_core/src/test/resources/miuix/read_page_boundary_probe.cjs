// Synthetic production-path fixtures from MiuixReadPageFixtureTest, never latest-user captures.
// Compare zero/double/triple prefixes at the same font/width; do not override body typography.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const {pathToFileURL} = require('node:url');

async function measureStructuralBoundaries(page) {
  return page.evaluate(() => {
    const families = ['Q', 'QS', 'P', 'T', 'M', 'C'];
    const ids = families.flatMap(f => ['0', '2', '3'].map(n => f + n)).concat(['PLAIN', 'ATTR', 'UNKNOWN']);
    const whitespace = node => node && node.nodeType === Node.TEXT_NODE && /^[\t\n\r\f ]*$/.test(node.textContent);
    const br = node => node && node.nodeType === Node.ELEMENT_NODE && node.tagName === 'BR';
    function marker(text) {
      const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        const offset = node.textContent.indexOf(text);
        if (offset < 0) continue;
        const range = document.createRange();
        range.setStart(node, offset); range.setEnd(node, offset + text.length);
        const boxes = [...range.getClientRects()].filter(r => r.width && r.height);
        return {node, boxes, first: boxes[0], last: boxes.at(-1)};
      }
      return null;
    }
    function precedingBrs(node) {
      const result = [];
      for (let n = node && node.previousSibling; n; n = n.previousSibling) {
        if (whitespace(n)) continue;
        if (!br(n)) break;
        result.unshift({attributes: [...n.attributes].map(a => [a.name, a.value])});
      }
      return result;
    }
    function followingBrCount(node) {
      let count = 0;
      for (let n = node && node.nextSibling; n; n = n.nextSibling) {
        if (whitespace(n)) continue;
        if (!br(n)) break;
        count++;
      }
      return count;
    }
    const cases = ids.map(id => {
      const a = marker(id + '_A'), b = marker(id + '_B'), c = marker(id + '_C');
      if (!a || !b || !c || !a.first || !b.first || !c.first) return {id, missing: true};
      const content = a.node.parentElement.closest('.comment-content');
      const card = content && content.closest('.comment-card');
      const header = card && card.querySelector('.comment-meta');
      const quote = a.node.parentElement.closest('.quote') || content && content.querySelector(':scope > .quote');
      const metadata = quote && quote.querySelector(':scope > .post-meta');
      const only = Boolean(metadata && [...quote.childNodes].every(n => n === metadata || whitespace(n)));
      const style = getComputedStyle(content || quote || a.node.parentElement);
      const anchor = id.startsWith('P') && id !== 'PLAIN' ? header
        : /^[TM][023]$/.test(id) ? quote : metadata;
      return {id, gap: anchor ? a.first.top - anchor.getBoundingClientRect().bottom : null,
        headerToBodyGap: header ? a.first.top - header.getBoundingClientRect().bottom : null,
        quoteHeight: quote && quote.getBoundingClientRect().height,
        metadataOnly: only, metadataOnlyMarked: Boolean(quote && quote.classList.contains('post-meta-only')),
        hasMetadata: Boolean(metadata), precedingBrs: precedingBrs(a.node),
        paragraphStepAB: b.first.top - a.last.top, paragraphStepBC: c.first.top - b.last.top,
        font: parseFloat(style.fontSize), lineHeight: parseFloat(style.lineHeight),
        wrappedMarker: [a, b, c].some(m => m.boxes.length !== 1)};
    });
    const outerA = marker('NESTED_OUTER_A'), outerB = marker('NESTED_OUTER_B');
    const outer = outerA && outerA.node.parentElement.closest('.quote');
    const nested = outer && outer.querySelector(':scope > .quote');
    return {viewport: innerWidth, documentWidth: document.documentElement.scrollWidth,
      commentCount: document.querySelectorAll('.comment-card').length, cases,
      nestedOuter: {found: Boolean(outerA && outerB && nested),
        before: followingBrCount(outerA && outerA.node), after: followingBrCount(nested)}};
  });
}

function structuralBoundaryViolations(measurement, manifest, miuix = true) {
  const issues = [], m = measurement;
  const guard = (ok, message) => {if (!ok) issues.push(message);};
  const byId = new Map(m.cases.map(c => [c.id, c]));
  guard(m.documentWidth <= m.viewport + 1, `horizontal overflow ${m.documentWidth}/${m.viewport}`);
  if (miuix) guard(m.commentCount === manifest.commentCaseCount,
    `comment count ${m.commentCount}/${manifest.commentCaseCount}`);
  for (const family of manifest.boundaryFamilies) {
    const baseline = byId.get(family + '0');
    guard(baseline && !baseline.missing, `${family} zero-break baseline missing`);
    for (const count of [0, 2, 3]) {
      const item = byId.get(family + count);
      guard(item && !item.missing, `${family}${count} missing`);
      if (!item || item.missing) continue;
      guard(!item.wrappedMarker, `${item.id} marker wrapped; paragraph oracle is invalid`);
      guard(item.paragraphStepAB > item.font * 1.5 && item.paragraphStepBC > item.paragraphStepAB * 1.4
        && Math.abs(2 * item.paragraphStepBC - 3 * item.paragraphStepAB) <= 2,
      `${item.id} internal double/triple paragraph BRs changed: ${item.paragraphStepAB}/${item.paragraphStepBC}`);
      if (!miuix) {
        guard(item.precedingBrs.length === count,
          `classic ${item.id} changed its source separators: ${item.precedingBrs.length}/${count}`);
        guard(!item.hasMetadata, `classic ${item.id} entered Miuix metadata rendering`);
        continue;
      }
      guard(item.precedingBrs.length === 0, `${item.id} left ${item.precedingBrs.length} structural BRs`);
      if (!baseline || baseline.missing) continue;
      guard(Number.isFinite(item.gap) && Number.isFinite(baseline.gap)
        && Math.abs(item.gap - baseline.gap) <= 1,
      `${item.id} first body line delayed versus zero-break baseline: ${item.gap}/${baseline.gap}px`);
      guard(Number.isFinite(item.gap) && item.gap <= item.font * .6 + (family === 'P' ? 8 : 2),
        `${item.id} absolute header/quote-to-body gap still contains an empty line: ${item.gap}px`);
      if (item.headerToBodyGap != null) guard(Math.abs(item.headerToBodyGap - baseline.headerToBodyGap) <= 1,
        `${item.id} avatar/name-to-body line box changed: ${item.headerToBodyGap}/${baseline.headerToBodyGap}px`);
      if (family === 'T' || family === 'M') {
        guard(item.metadataOnly && item.metadataOnlyMarked, `${item.id} attribution-only quote gained an empty body`);
        guard(Math.abs(item.quoteHeight - baseline.quoteHeight) <= 1,
          `${item.id} quote keeps an extra inline line box: height ${item.quoteHeight}/${baseline.quoteHeight}px`);
      } else if (family !== 'P') guard(!item.metadataOnly && !item.metadataOnlyMarked,
        `${item.id} real quote prose was marked metadata-only`);
    }
  }
  for (const [id, expected] of [['PLAIN', 2], ['ATTR', 2], ['UNKNOWN', 3]]) {
    const item = byId.get(id);
    guard(item && !item.missing, `${id} protection fixture missing`);
    if (!item || item.missing) continue;
    guard(item.precedingBrs.length === expected, `${id} body-owned BRs changed: ${item.precedingBrs.length}/${expected}`);
    if (id === 'ATTR') guard(item.precedingBrs[0] && item.precedingBrs[0].attributes.some(a => a[0] === 'class' && a[1] === 'body-break'),
      'Attributed BR lost its body-break class');
    if (id === 'UNKNOWN') guard(!item.hasMetadata, 'Unrecognized header entered metadata compaction');
  }
  guard(m.nestedOuter.found && m.nestedOuter.before === 2 && m.nestedOuter.after === 2,
    `Nested quote inside prose lost outer paragraph breaks: ${JSON.stringify(m.nestedOuter)}`);
  return issues;
}

async function runBoundaryRegression(root) {
  const {chromium} = require('playwright-core');
  const evidence = path.join(root, '.hermes/evidence/miuix-readpage-boundary');
  const manifest = JSON.parse(fs.readFileSync(path.join(evidence, 'manifest.json'), 'utf8'));
  if (manifest.synthetic !== true || manifest.latestUserCapture !== false) throw new Error('Synthetic fixture provenance must be explicit');
  const pages = fs.readdirSync(evidence).filter(n => n.endsWith('.html') && !n.endsWith('.android.html')).sort();
  if (pages.length !== manifest.pageCount) throw new Error(`fixture count ${pages.length}/${manifest.pageCount}`);
  const browser = await chromium.launch({executablePath: process.env.MIUIX_CHROMIUM_PATH || '/Applications/Helium.app/Contents/MacOS/Helium', headless: true});
  const results = [];
  try {
    for (const fixture of pages) {
      const miuix = fixture.startsWith('miuix');
      const android = fs.readFileSync(path.join(evidence, fixture.replace('.html', '.android.html')));
      for (const width of miuix ? [360, 768] : [360]) {
        const page = await browser.newPage({viewport: {width, height: 1200}});
        const blocked = [];
        await page.route('**/*', route => {
          if (/^https?:/i.test(route.request().url())) {blocked.push(route.request().url()); return route.abort();}
          return route.continue();
        });
        await page.goto(pathToFileURL(path.join(evidence, fixture)).href);
        await page.evaluate(() => document.fonts.ready);
        const measurement = await measureStructuralBoundaries(page);
        const violations = structuralBoundaryViolations(measurement, manifest, miuix);
        results.push({fixture, width, synthetic: true, latestUserCapture: false, deviceVerified: false,
          nativeTextZoomVerified: false, androidHtmlSha256: crypto.createHash('sha256').update(android).digest('hex'),
          blockedNetworkRequests: blocked.length, measurement, violations});
        fs.writeFileSync(path.join(evidence, 'boundary-dom-regression.json'), JSON.stringify({
          kind: 'synthetic-production-read-page-boundary', caseCount: results.length, results}, null, 2));
        if (miuix && width === 360 && fixture.includes('input24')) await page.screenshot({
          path: path.join(evidence, fixture.replace('.html', '-synthetic-regression.png')), fullPage: true});
        await page.close();
      }
    }
  } finally {await browser.close();}
  const failed = results.filter(r => r.violations.length);
  console.log(JSON.stringify({caseCount: results.length, failedCases: failed.length,
    evidence: path.join(evidence, 'boundary-dom-regression.json'),
    firstFailure: failed[0] && {fixture: failed[0].fixture, width: failed[0].width, violations: failed[0].violations}}, null, 2));
  if (failed.length) process.exitCode = 1;
}

module.exports = {measureStructuralBoundaries, structuralBoundaryViolations};
if (require.main === module) runBoundaryRegression(path.resolve(process.argv[2] || '.')).catch(e => {console.error(e); process.exitCode = 1;});
