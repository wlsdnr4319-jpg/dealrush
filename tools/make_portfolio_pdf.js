// tools/portfolio/portfolio.html 을 A4 PDF(docs/portfolio.pdf)와 페이지별 미리보기 PNG 로 만든다.
// 사용법: PRETENDARD_DIR=<pretendard woff2 폴더> node tools/make_portfolio_pdf.js
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const ROOT = path.resolve(__dirname, '..');
const SRC = path.join(ROOT, 'tools', 'portfolio', 'portfolio.html');
const PDF = path.join(ROOT, 'docs', 'portfolio.pdf');
const PREVIEW = path.join(ROOT, 'build', 'portfolio');

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 900, height: 1200 }, deviceScaleFactor: 1 });
  await page.goto('file://' + SRC);

  const fontDir = process.env.PRETENDARD_DIR;
  if (fontDir) {
    const faces = [[400, 'Regular'], [500, 'Medium'], [600, 'SemiBold'], [700, 'Bold'], [800, 'ExtraBold']]
      .map(([w, n]) => `@font-face{font-family:'Pretendard';font-weight:${w};src:url('file://${fontDir}/Pretendard-${n}.woff2') format('woff2');}`)
      .join('');
    await page.addStyleTag({ content: faces });
  }
  await page.evaluate(() => document.fonts.ready);
  await page.waitForLoadState('networkidle');

  // 넘친 페이지가 있으면 알려준다
  const overflow = await page.$$eval('.page', (pages) => pages
    .map((p, i) => ({ i: i + 1, over: p.scrollHeight - p.clientHeight }))
    .filter((x) => x.over > 1));
  if (overflow.length) console.warn('overflow:', JSON.stringify(overflow));

  await page.emulateMedia({ media: 'print' });
  await page.pdf({ path: PDF, format: 'A4', printBackground: true, preferCSSPageSize: true });

  fs.mkdirSync(PREVIEW, { recursive: true });
  await page.emulateMedia({ media: 'screen' });
  const pages = await page.$$('.page');
  for (let i = 0; i < pages.length; i++) {
    await pages[i].screenshot({ path: path.join(PREVIEW, `page-${i + 1}.png`) });
  }
  console.log(`pdf: ${PDF} (${pages.length} pages), preview: ${PREVIEW}`);
  await browser.close();
})();
