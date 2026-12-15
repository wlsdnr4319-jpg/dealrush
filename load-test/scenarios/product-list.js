// [문제 1] 카테고리별 최신 상품 목록 — 사용자가 한 카테고리에 들어와 5페이지까지 스크롤한다.
//   VERSION=v1 : OFFSET 페이징 (page=0..4)
//   VERSION=v2 : 커서 페이징 (응답의 nextCursor 로 다음 페이지 요청)
// closed model: VU 들이 쉬지 않고 요청 → 서버가 낼 수 있는 최대 처리량을 본다.
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const VERSION = __ENV.VERSION || 'v1';
const VUS = Number(__ENV.VUS || 50);
const PAGES_PER_VISIT = 5;

export const options = {
  scenarios: {
    browse: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '20s', target: VUS },
        { duration: '1m30s', target: VUS },
        { duration: '10s', target: 0 },
      ],
      gracefulRampDown: '30s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function () {
  const categoryId = 1 + Math.floor(Math.random() * 50);

  if (VERSION === 'v1') {
    for (let page = 0; page < PAGES_PER_VISIT; page++) {
      const res = http.get(`${BASE}/api/v1/products?categoryId=${categoryId}&page=${page}&size=20`, {
        tags: { name: 'GET /api/v1/products' },
      });
      if (!check(res, { 'status is 200': (r) => r.status === 200 })) return;
    }
    return;
  }

  let cursorParam = '';
  for (let i = 0; i < PAGES_PER_VISIT; i++) {
    const res = http.get(`${BASE}/api/v2/products?categoryId=${categoryId}&size=20${cursorParam}`, {
      tags: { name: 'GET /api/v2/products' },
    });
    if (!check(res, { 'status is 200': (r) => r.status === 200 })) return;
    const body = res.json();
    if (!body.hasNext) return;
    cursorParam = `&cursor=${encodeURIComponent(body.nextCursor)}`;
  }
}
