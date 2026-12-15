// 외부 PG(결제대행사) 승인 API 를 흉내 내는 mock 서버.
// 실제 PG 처럼 응답에 수백 ms 가 걸린다. 지연 시간은 환경변수나 /admin/latency 로 바꿀 수 있다.
const http = require('node:http');
const { randomUUID } = require('node:crypto');

let minMs = Number(process.env.LATENCY_MIN_MS ?? 300);
let maxMs = Number(process.env.LATENCY_MAX_MS ?? 700);
let inFlight = 0;

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://localhost');

  if (url.pathname === '/admin/latency') {
    if (url.searchParams.has('min')) minMs = Number(url.searchParams.get('min'));
    if (url.searchParams.has('max')) maxMs = Number(url.searchParams.get('max'));
    res.writeHead(200, { 'content-type': 'application/json' });
    return res.end(JSON.stringify({ minMs, maxMs, inFlight }));
  }

  if (req.method === 'POST' && url.pathname === '/v1/payments/confirm') {
    let body = '';
    req.on('data', (chunk) => (body += chunk));
    req.on('end', () => {
      inFlight++;
      const delay = minMs + Math.random() * (maxMs - minMs);
      setTimeout(() => {
        inFlight--;
        res.writeHead(200, { 'content-type': 'application/json' });
        res.end(JSON.stringify({ paymentKey: `pay_${randomUUID().replaceAll('-', '').slice(0, 24)}`, status: 'DONE' }));
      }, delay);
    });
    return;
  }

  res.writeHead(404, { 'content-type': 'application/json' });
  res.end(JSON.stringify({ message: 'not found' }));
});

server.keepAliveTimeout = 65_000;
server.listen(9000, () => console.log(`mock-pg listening on :9000 (latency ${minMs}~${maxMs}ms)`));
