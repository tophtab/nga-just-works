// Offline DOM guard for MiuixReadPageFixtureTest. Integrate these exports in the parent browser suite.
// Never add a body font override: it misses em-sized metadata and cannot emulate WebView textZoom.
const fs = require('node:fs');
const path = require('node:path');
const {pathToFileURL} = require('node:url');

async function measureReadPageSpacing(page) {
  return page.evaluate(() => {
    const box = rect => rect && ({top: rect.top, bottom: rect.bottom, height: rect.height,
      left: rect.left, right: rect.right, width: rect.width});
    function textBoxes(element, skipMetadata = false) {
      if (!element) return [];
      const walker = document.createTreeWalker(element, NodeFilter.SHOW_TEXT);
      const result = [];
      for (let node = walker.nextNode(); node; node = walker.nextNode()) {
        if (!node.textContent.trim()) continue;
        if (skipMetadata && node.parentElement.closest('.post-meta')) continue;
        const range = document.createRange();
        range.selectNodeContents(node);
        for (const rect of range.getClientRects()) if (rect.width && rect.height) result.push(box(rect));
      }
      return result;
    }
    const css = element => element && getComputedStyle(element);
    // Independent DOM truth: BRs, NBSPs, comments and empty body elements are not metadata.
    // Do not use :only-child: metadata followed by a bare text node is still element-only-child.
    const metadataOnlyQuote = (quote, metadata) => Boolean(quote && metadata
      && [...quote.childNodes].every(node => node === metadata
        || node.nodeType === Node.TEXT_NODE && /^[\t\n\r\f ]*$/.test(node.textContent)));
    const cards = [...document.querySelectorAll('.comment-card')].map((card, index) => {
      const header = card.querySelector('.comment-meta');
      const author = header.querySelector('.post-meta-author');
      const time = header.querySelector('.post-meta-time');
      const content = card.querySelector('.comment-content');
      const quote = content.querySelector('.quote');
      const metadata = quote && quote.querySelector(':scope > .post-meta');
      const authorBoxes = textBoxes(author), timeBoxes = textBoxes(time), bodyBoxes = textBoxes(content, true);
      const metadataTextBoxes = textBoxes(metadata);
      const firstBody = bodyBoxes[0], firstTime = timeBoxes[0], lastAuthor = authorBoxes.at(-1);
      const metadataOnly = metadataOnlyQuote(quote, metadata);
      const lastBodyA = bodyBoxes.find(rect => rect === firstBody);
      return {index, author: author.textContent, header: box(header.getBoundingClientRect()),
        authorElement: box(author.getBoundingClientRect()), timeElement: time && box(time.getBoundingClientRect()),
        authorBoxes, timeBoxes, bodyBoxes, firstBody, quote: quote && box(quote.getBoundingClientRect()),
        metadata: metadata && box(metadata.getBoundingClientRect()), metadataOnly,
        metadataOnlyMarked: Boolean(quote && quote.classList.contains('post-meta-only')),
        metadataElementOnlyChild: metadata && metadata.matches(':only-child'),
        metadataMarginBottom: metadata && parseFloat(css(metadata).marginBottom),
        authorFont: parseFloat(css(author).fontSize), authorLineHeight: parseFloat(css(author).lineHeight),
        contentFont: parseFloat(css(content).fontSize), contentLineHeight: parseFloat(css(content).lineHeight),
        rowGap: parseFloat(css(header).rowGap), headerMarginBottom: parseFloat(css(header).marginBottom),
        authorTimeElementGap: time && time.getBoundingClientRect().top - author.getBoundingClientRect().bottom,
        authorTimeTextGap: firstTime && firstTime.top - lastAuthor.bottom,
        headerToBodyTextGap: firstBody && firstBody.top - header.getBoundingClientRect().bottom,
        quoteToBodyTextGap: metadataOnly && firstBody && firstBody.top - quote.getBoundingClientRect().bottom,
        metadataTextToBodyTextGap: metadata && firstBody && firstBody.top - Math.max(...metadataTextBoxes.map(rect => rect.bottom)),
        metadataToBodyTextGap: metadata && !metadataOnly && firstBody && firstBody.top - metadata.getBoundingClientRect().bottom,
        paragraphStep: bodyBoxes.length > 1 ? bodyBoxes[1].top - lastBodyA.top : null};
    });
    const quotes = [...document.querySelectorAll('body > .quote, body > span > .quote')].map(quote => {
      const metadata = quote.querySelector(':scope > .post-meta');
      const bodies = textBoxes(quote, true);
      return {text: quote.textContent, body: bodies[0], metadata: metadata && box(metadata.getBoundingClientRect()),
        metadataOnly: metadataOnlyQuote(quote, metadata), metadataMarginBottom: metadata && parseFloat(css(metadata).marginBottom),
        metadataOnlyMarked: quote.classList.contains('post-meta-only'),
        metadataElementOnlyChild: metadata && metadata.matches(':only-child'),
        contentFont: parseFloat(css(quote).fontSize), metadataFont: metadata && parseFloat(css(metadata).fontSize),
        lineHeight: css(quote).lineHeight,
        metadataToBodyTextGap: metadata && bodies[0] && bodies[0].top - metadata.getBoundingClientRect().bottom,
        paragraphStep: bodies.length > 1 ? bodies[1].top - bodies[0].top : null};
    });
    const buttons = [...document.querySelectorAll('button.attach-show')].map(button => ({
      collapse: button.classList.contains('collapse-show'), text: button.textContent,
      inCard: Boolean(button.closest('div.quote, .comment-card')),
      foreground: css(button).color, background: css(button).backgroundColor,
      font: css(button).fontSize, roleType: button.getAttribute('type')}));
    return {viewport: innerWidth, documentWidth: document.documentElement.scrollWidth,
      bodyFont: getComputedStyle(document.body).fontSize, cards, quotes, buttons};
  });
}

function luminance(rgb) {
  const channels = rgb.match(/[\d.]+/g).slice(0, 3).map(Number).map(c => c / 255);
  return channels.map(c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4)
    .reduce((sum, c, i) => sum + c * [.2126, .7152, .0722][i], 0);
}

function spacingViolations(measurement, dark) {
  const issues = [];
  const guard = (condition, message) => {if (!condition) issues.push(message);};
  const m = measurement;
  guard(m.documentWidth <= m.viewport + 1, `horizontal overflow ${m.documentWidth}/${m.viewport}`);
  guard(m.cards.length === 8, `expected 8 real builder comments, found ${m.cards.length}`);
  for (const card of m.cards) {
    const name = `card${card.index}`;
    if (card.quote) guard(card.metadataOnlyMarked === card.metadataOnly,
      `${name} renderer metadata-only marker disagrees with quote child nodes`);
    guard(card.rowGap <= 2.1, `${name} computed metadata row gap ${card.rowGap} > 2px`);
    guard(card.authorLineHeight <= card.authorFont * 1.3 + .1,
      `${name} computed metadata line-height ${card.authorLineHeight} > 1.3`);
    if (card.timeElement) {
      guard(card.authorTimeElementGap <= 2.1, `${name} author/time element gap ${card.authorTimeElementGap} > 2px`);
      guard(card.authorTimeTextGap <= Math.max(8, card.authorFont * .4) + .1,
        `${name} author/time text-line gap ${card.authorTimeTextGap} is excessive`);
    }
    guard(card.headerMarginBottom <= 6.1, `${name} header/body margin ${card.headerMarginBottom} > 6px`);
    if (card.metadataOnly) {
      guard(card.metadataMarginBottom === 0, `${name} metadata-only quote keeps ${card.metadataMarginBottom}px prose margin`);
      // The former card3 exemption approved the user's residual empty line. Only paragraphs
      // after actual body text (checked below) are meaningful; attribution prefixes are not.
      guard(card.quoteToBodyTextGap <= card.contentFont * .6 + 2,
        `${name} quote/body text gap ${card.quoteToBodyTextGap} contains a redundant header line`);
      guard(card.metadataTextToBodyTextGap <= card.contentFont * .6 + 10,
        `${name} metadata text/body text gap ${card.metadataTextToBodyTextGap} is excessive`);
    }
    if (card.metadataToBodyTextGap != null && card.metadataToBodyTextGap !== false) {
      guard(card.metadataMarginBottom >= 4,
        `${name} prose quote lost its metadata/body spacing; :only-child does not detect text nodes`);
      guard(card.metadataToBodyTextGap <= card.contentFont * .6 + 2,
        `${name} metadata/body text gap ${card.metadataToBodyTextGap} contains a redundant header line`);
    }
  }
  const stripped = m.cards[0];
  guard(stripped.headerToBodyTextGap <= stripped.contentFont * .6 + 8,
    `stripped PID header left an empty line: ${stripped.headerToBodyTextGap}px`);
  // These are genuine source paragraphs/leading blank lines and may not be globally trimmed.
  for (const index of [0, 3, 4, 5, 6]) {
    const card = m.cards[index];
    guard(Math.abs(card.paragraphStep - 2 * card.contentLineHeight) <= 1,
      `card${index} lost a legitimate blank paragraph: step ${card.paragraphStep}/${card.contentLineHeight}`);
  }
  guard(m.cards[5].headerToBodyTextGap >= m.cards[5].contentLineHeight,
    'plain comment lost its meaningful leading BR');
  const regular = m.quotes.find(q => q.text.includes('Q_BODY_A'));
  const sized = m.quotes.find(q => q.text.includes('Q_SIZED_A'));
  guard(regular && sized && sized.contentFont > regular.contentFont * 1.4,
    'font matrix did not exercise real ForumDecoder [size=142] output');
  for (const quote of m.quotes) {
    guard(quote.metadataOnlyMarked === quote.metadataOnly,
      `standalone renderer metadata-only marker disagrees with quote child nodes`);
    if (quote.metadataOnly) guard(quote.metadataMarginBottom === 0,
      `standalone metadata-only quote keeps ${quote.metadataMarginBottom}px prose margin`);
    else {
      guard(quote.metadataMarginBottom >= 4,
        `standalone prose quote lost its metadata/body spacing; :only-child does not detect text nodes`);
      guard(quote.metadataToBodyTextGap <= quote.contentFont * .6 + 2,
        `standalone ${quote.text.slice(-25)} metadata/body gap ${quote.metadataToBodyTextGap}`);
    }
  }
  const attachment = m.buttons.find(b => !b.collapse);
  guard(Boolean(attachment), 'final HtmlBuilder attachment button missing');
  if (attachment) guard(dark
    ? attachment.background === 'rgb(58, 58, 58)' && attachment.foreground === 'rgb(39, 122, 247)'
    : attachment.background === 'rgb(255, 255, 255)' && attachment.foreground === 'rgb(52, 130, 255)',
  'attachment colors changed while making collapse inverse');
  for (const button of m.buttons.filter(b => b.collapse)) {
    const bg = luminance(button.background), fg = luminance(button.foreground);
    guard(button.background === (button.inCard ? 'rgb(255, 255, 255)' : 'rgb(240, 240, 240)')
      && button.foreground === 'rgb(51, 51, 51)',
    `${dark ? 'dark' : 'light'} collapse must exchange gray/white surfaces: ${button.background}/${button.foreground}`);
    guard((Math.max(bg, fg) + .05) / (Math.min(bg, fg) + .05) >= 4.5,
      `collapse text contrast < 4.5:1: ${button.background}/${button.foreground}`);
  }
  return issues;
}

async function verifyReadPageCollapseBehavior(page) {
  const buttons = page.locator('.collapse-show');
  if (await buttons.count() !== 2) return {passed: false, reason: 'production nested collapse pair missing'};
  const outer = buttons.first();
  const state = () => outer.evaluate(button => ({display: getComputedStyle(button.nextElementSibling).display,
    text: button.textContent, foreground: getComputedStyle(button).color, background: getComputedStyle(button).backgroundColor}));
  const before = await state();
  await outer.click();
  const open = await state();
  await buttons.nth(1).click();
  const innerOpen = await buttons.nth(1).evaluate(button => getComputedStyle(button.nextElementSibling).display !== 'none');
  await outer.click();
  const closed = await state();
  return {passed: before.display === 'none' && open.display !== 'none' && open.text.includes('隐藏')
    && innerOpen && closed.display === 'none' && closed.text.includes('显示')
    && before.foreground === open.foreground && before.background === open.background
    && before.foreground === closed.foreground && before.background === closed.background,
  before, open, innerOpen, closed};
}

async function runRegression(root) {
  const {chromium} = require('playwright-core');
  const evidence = path.join(root, '.hermes/evidence/miuix-readpage-spacing');
  const pages = fs.readdirSync(evidence).filter(name => name.endsWith('.html') && !name.endsWith('.android.html')).sort();
  const manifest = JSON.parse(fs.readFileSync(path.join(evidence, 'manifest.json'), 'utf8'));
  if (pages.length !== manifest.pageCount) throw new Error(`fixture count ${pages.length}/${manifest.pageCount}`);
  const browser = await chromium.launch({executablePath: process.env.MIUIX_CHROMIUM_PATH || '/Applications/Helium.app/Contents/MacOS/Helium', headless: true});
  const results = [];
  try {
    for (const fixture of pages) {
      const miuix = fixture.startsWith('miuix');
      for (const width of miuix ? [360, 768] : [360]) {
        const page = await browser.newPage({viewport: {width, height: 1200}});
        const blocked = [];
        await page.route('**/*', route => {
          if (/^https?:/i.test(route.request().url())) {blocked.push(route.request().url()); return route.abort();}
          return route.continue();
        });
        await page.goto(pathToFileURL(path.join(evidence, fixture)).href);
        await page.evaluate(() => document.fonts.ready);
        const measurement = await measureReadPageSpacing(page);
        const violations = miuix ? spacingViolations(measurement, fixture.includes('-dark-')) : [];
        const interaction = miuix ? await verifyReadPageCollapseBehavior(page) : null;
        if (interaction && !interaction.passed) violations.push('real script open/nested/close or inverse colors changed after toggle');
        results.push({fixture, width, nativeTextZoomVerified: false, blockedNetworkRequests: blocked.length,
          measurement, interaction, violations});
        // Persist every page so a later Chromium failure does not discard earlier root-cause evidence.
        fs.writeFileSync(path.join(evidence, 'spacing-dom-regression.json'), JSON.stringify({
          kind: 'production-read-page-spacing-regression', deviceVerified: false, caseCount: results.length, results}, null, 2));
        if (miuix && width === 360 && fixture.includes('input24')) {
          await page.screenshot({path: path.join(evidence, fixture.replace('.html', '-regression.png')), fullPage: true});
        }
        await page.close();
      }
    }
  } finally {await browser.close();}
  const failed = results.filter(result => result.violations.length);
  console.log(JSON.stringify({caseCount: results.length, miuixCases: results.filter(r => r.fixture.startsWith('miuix')).length,
    failedCases: failed.length, evidence: path.join(evidence, 'spacing-dom-regression.json'),
    firstFailure: failed[0] && {fixture: failed[0].fixture, width: failed[0].width, violations: failed[0].violations}}, null, 2));
  if (failed.length) process.exitCode = 1;
}

module.exports = {measureReadPageSpacing, spacingViolations, verifyReadPageCollapseBehavior};
if (require.main === module) runRegression(path.resolve(process.argv[2] || '.')).catch(error => {console.error(error); process.exitCode = 1;});