// [문제 4] 주문(외부 PG 결제 포함) 트래픽 + 일반 조회 트래픽을 동시에 흘린다.
//   orders : 초당 30건 주문 (PG 응답 300~700ms)
//   browse : 초당 100건 상품 상세 조회 (PK 조회, 주문과 무관한 가벼운 API)
// 주문 쪽 문제가 상관없는 조회 API 까지 번지는지(장애 전파)를 본다. open model(도착률 고정).
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const VERSION = __ENV.VERSION || 'v1';
const ORDER_RATE = Number(__ENV.ORDER_RATE || 30);
const BROWSE_RATE = Number(__ENV.BROWSE_RATE || 100);

export const options = {
  scenarios: {
    orders: {
      executor: 'constant-arrival-rate',
      rate: ORDER_RATE,
      timeUnit: '1s',
      duration: '2m',
      preAllocatedVUs: 100,
      maxVUs: 1500,
      exec: 'order',
    },
    browse: {
      executor: 'constant-arrival-rate',
      rate: BROWSE_RATE,
      timeUnit: '1s',
      duration: '2m',
      preAllocatedVUs: 50,
      maxVUs: 1500,
      exec: 'browse',
    },
  },
  thresholds: {
    'http_req_failed{scenario:orders}': ['rate<0.01'],
    'http_req_failed{scenario:browse}': ['rate<0.01'],
    'http_req_duration{scenario:orders}': ['p(95)<1500'],
    'http_req_duration{scenario:browse}': ['p(95)<200'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export function order() {
  const body = JSON.stringify({
    userId: 1 + Math.floor(Math.random() * 100000),
    productId: 1 + Math.floor(Math.random() * 1000000),
    quantity: 1,
  });
  const res = http.post(`${BASE}/api/${VERSION}/orders`, body, {
    headers: { 'Content-Type': 'application/json' },
    tags: { name: `POST /api/${VERSION}/orders` },
  });
  check(res, { 'order 200': (r) => r.status === 200 });
}

export function browse() {
  const id = 1 + Math.floor(Math.random() * 1000000);
  const res = http.get(`${BASE}/api/v1/products/${id}`, { tags: { name: 'GET /api/v1/products/{id}' } });
  check(res, { 'detail 200': (r) => r.status === 200 });
}
