// HTML 파일의 특정 요소를 PNG 로 저장한다.
// 사용법: node tools/render_html.js <in.html> <out.png> [selector=.figure] [width=1200]
const { chromium } = require('playwright');
const path = require('path');

(async () => {
  const [input, out, selector = '.figure', width = '1200'] = process.argv.slice(2);
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: Number(width), height: 800 }, deviceScaleFactor: 2 });
  await page.goto('file://' + path.resolve(input));
  await page.evaluate(() => document.fonts.ready);
  const els = await page.$$(selector);
  if (els.length === 1) {
    await els[0].screenshot({ path: out });
  } else {
    // 여러 개면 out 이름 뒤에 -1, -2 ... 를 붙인다
    for (let i = 0; i < els.length; i++) {
      const id = await els[i].getAttribute('data-name');
      await els[i].screenshot({ path: out.replace(/\.png$/, `-${id || i + 1}.png`) });
    }
  }
  await browser.close();
})();
