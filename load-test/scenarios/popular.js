// [문제 2] 메인 화면 인기 상품 TOP 10 — 모든 방문자가 첫 화면에서 호출하는 API.
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const VERSION = __ENV.VERSION || 'v1';
const VUS = Number(__ENV.VUS || 50);

export const options = {
  scenarios: {
    main_page: {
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
    http_req_duration: ['p(95)<300'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export default function () {
  const res = http.get(`${BASE}/api/${VERSION}/products/popular`, {
    tags: { name: `GET /api/${VERSION}/products/popular` },
  });
  check(res, {
    'status is 200': (r) => r.status === 200,
    'has 10 items': (r) => r.status === 200 && r.json().length === 10,
  });
}
