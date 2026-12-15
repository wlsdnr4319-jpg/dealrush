// Grafana 대시보드를 테스트 구간(from~to)으로 캡처한다.
// 사용법: node tools/grafana_shot.js <fromEpochSec> <toEpochSec> <out.png> [panelId] [width] [height]
const { chromium } = require('playwright');

(async () => {
  const [from, to, out, panelId, w, h] = process.argv.slice(2);
  const fromMs = Number(from) * 1000;
  const toMs = Number(to) * 1000;
  const base = 'http://localhost:3000';
  const url = panelId
    ? `${base}/d-solo/dealrush/dealrush?orgId=1&from=${fromMs}&to=${toMs}&panelId=${panelId}&theme=dark&tz=Asia%2FSeoul`
    : `${base}/d/dealrush/dealrush?orgId=1&from=${fromMs}&to=${toMs}&kiosk&theme=dark&tz=Asia%2FSeoul`;
  const browser = await chromium.launch();
  const page = await browser.newPage({
    viewport: { width: Number(w || 1600), height: Number(h || (panelId ? 420 : 1700)) },
    deviceScaleFactor: 2,
  });
  page.on('console', (m) => { if (m.type() === 'error') console.error('[console]', m.text().slice(0, 200)); });
  await page.goto(url, { waitUntil: 'networkidle' });
  await page.waitForTimeout(4000);
  await page.screenshot({ path: out });
  await browser.close();
})();
