// [문제 3] 선착순 쿠폰 1,000장 — 사용자 5,000명이 동시에 몰리고, 각자 버튼을 두 번 누른다(따닥).
//   총 10,000 요청. 정답: 발급 1,000건, 사용자당 최대 1건.
import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const VERSION = __ENV.VERSION || 'v1';
const EVENT_ID = __ENV.EVENT_ID || 1;
const USERS = Number(__ENV.USERS || 5000);

const success = new Counter('coupon_success');
const soldOut = new Counter('coupon_sold_out');
const duplicate = new Counter('coupon_duplicate');

export const options = {
  scenarios: {
    rush: {
      executor: 'shared-iterations',
      vus: Number(__ENV.VUS || 200),
      iterations: USERS,
      maxDuration: '5m',
    },
  },
  summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)'],
};

export function setup() {
  const res = http.post(`${BASE}/api/admin/coupon-events/${EVENT_ID}/reset`);
  check(res, { 'reset ok': (r) => r.status === 200 });
}

export default function () {
  const userId = exec.scenario.iterationInTest + 1;
  const req = {
    method: 'POST',
    url: `${BASE}/api/${VERSION}/coupon-events/${EVENT_ID}/issue`,
    body: JSON.stringify({ userId }),
    params: { headers: { 'Content-Type': 'application/json' }, tags: { name: `POST /api/${VERSION}/coupon-events/{id}/issue` } },
  };
  // 같은 사용자의 요청 2개를 동시에 보낸다 (버튼 연타)
  const responses = http.batch([req, req]);
  for (const res of responses) {
    if (!check(res, { 'status is 200': (r) => r.status === 200 })) continue;
    const result = res.json('result');
    if (result === 'SUCCESS') success.add(1);
    else if (result === 'SOLD_OUT') soldOut.add(1);
    else if (result === 'DUPLICATE') duplicate.add(1);
  }
}
