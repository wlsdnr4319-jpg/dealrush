#!/usr/bin/env bash
# 사용법: ./load-test/run.sh <scenario> <label> [KEY=VALUE ...]
#   예) ./load-test/run.sh product-list 01-product-list-v1-baseline VERSION=v1 VUS=50
# 결과: load-test/results/<label>.txt (콘솔 요약), <label>.json (지표), runs.csv (시작/종료 시각)
set -euo pipefail
cd "$(dirname "$0")"
SCENARIO=$1; LABEL=$2; shift 2
ENV_ARGS=()
for kv in "$@"; do ENV_ARGS+=(-e "$kv"); done

# 이전 테스트의 잔여 요청이 끝날 때까지(활성 DB 커넥션 0) 기다린 뒤 시작한다
until [ "$(curl -s localhost:8081/actuator/prometheus | awk '/^hikaricp_connections_active/ {print int($2)}')" = "0" ]; do sleep 2; done

START=$(date +%s)
docker run --rm --network host --user "$(id -u):$(id -g)" \
  -v "$PWD":/work -w /work \
  -e K6_PROMETHEUS_RW_SERVER_URL=http://localhost:9090/api/v1/write \
  -e K6_PROMETHEUS_RW_TREND_STATS="p(95),p(99),avg" \
  -e K6_PROMETHEUS_RW_PUSH_INTERVAL=5s \
  "${ENV_ARGS[@]}" \
  grafana/k6:latest run --no-color \
    -o experimental-prometheus-rw \
    --tag testid="$LABEL" \
    --summary-export "results/$LABEL.json" \
    "scenarios/$SCENARIO.js" 2>&1 | tee "results/$LABEL.txt" | grep -vE '^\s*(running|default|browse|orders|rush|main_page) ' || true
END=$(date +%s)
echo "$LABEL,$SCENARIO,$START,$END,$*" >> results/runs.csv
echo "[run.sh] $LABEL finished: $(date -d @"$START" '+%H:%M:%S') ~ $(date -d @"$END" '+%H:%M:%S')"
