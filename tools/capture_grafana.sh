#!/usr/bin/env bash
# 각 부하 테스트 구간의 Grafana 화면을 docs/images 로 캡처한다.
# 사용법: tools/capture_grafana.sh   (Grafana 가 localhost:3000 에서 떠 있어야 함)
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=docs/images
mkdir -p "$OUT"
export NODE_PATH=${NODE_PATH:-$(npm root -g)}

window() { # label → "start end"
  # 테스트를 연달아 돌렸기 때문에 rate([30s]) 에 직전 테스트 꼬리가 섞이지 않도록 시작 30초 뒤부터 그린다
  local r; r=$(grep "^$1," load-test/results/runs.csv | cut -d, -f3,4)
  echo "$(( ${r%,*} + 30 )) $(( ${r#*,} + 10 ))"
}
overview() { read -r s e < <(window "$1"); node tools/grafana_shot.js "$s" "$e" "$OUT/grafana-$1.png" "" 1600 900; }
panel() {   # label panelId name [width height]
  read -r s e < <(window "$1"); node tools/grafana_shot.js "$s" "$e" "$OUT/panel-$1-$3.png" "$2" "${4:-900}" "${5:-420}"
}

for l in 01-product-list-v1-baseline 05-product-list-v1-index 07-product-list-v2 \
         02-popular-v1-baseline 06-popular-v1-index 08-popular-v2-cache \
         04-order-v1-baseline 14-order-v2-osiv-on 15-order-v2-osiv-off 16-order-v2-pg-slow; do
  overview "$l"
done

# 패널 단위 (id 는 infra/grafana/dashboards/dealrush.json 참고)
for l in 01-product-list-v1-baseline 07-product-list-v2 02-popular-v1-baseline 08-popular-v2-cache; do
  panel "$l" 15 container-cpu
  panel "$l" 17 mysql-rows-read
done
for l in 01-product-list-v1-baseline 04-order-v1-baseline 14-order-v2-osiv-on 15-order-v2-osiv-off; do
  panel "$l" 12 hikari
done
for l in 04-order-v1-baseline 14-order-v2-osiv-on 15-order-v2-osiv-off 16-order-v2-pg-slow; do
  panel "$l" 8 api-p95
  panel "$l" 14 tomcat
  panel "$l" 19 k6-latency
done
for l in 01-product-list-v1-baseline 07-product-list-v2; do
  panel "$l" 10 sql-per-request
done

# 쿠폰 테스트는 5~30초로 짧아 5초 간격 스크레이프로는 구간이 뭉개져 Grafana 캡처를 쓰지 않는다
# (결과는 k6 요약과 /api/admin/coupon-events/{id}/stats 정합성 검증으로 확인)
echo "done: $(ls "$OUT" | wc -l) images"
