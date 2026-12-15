# Grafana 대시보드(infra/grafana/dashboards/dealrush.json)를 코드로 생성한다.
# 사용법: python3 tools/build_dashboard.py infra/grafana/dashboards/dealrush.json
# fresh(): 최근 15초 안에 갱신된 시계열만 그린다. 테스트를 연달아 돌리면 끝난 테스트의 마지막 값이
#          Prometheus 조회 기본 범위(5분) 동안 계속 보여서 다음 테스트 그래프에 섞이기 때문.
import json, sys

API = 'uri=~"/api/.*", uri!~"/api/admin.*"'
DS = {"type": "prometheus", "uid": "prometheus"}
panels = []
pid = [0]

def nid():
    pid[0] += 1
    return pid[0]

def target(expr, legend, ref):
    return {"datasource": DS, "expr": expr, "legendFormat": legend, "refId": ref, "range": True}

def stat(title, expr, unit, x, w, thresholds, decimals=None, desc="", calc="mean"):
    p = {
        "id": nid(), "type": "stat", "title": title, "description": desc, "datasource": DS,
        "gridPos": {"x": x, "y": 0, "w": w, "h": 4},
        "targets": [target(expr, title, "A")],
        "fieldConfig": {"defaults": {"unit": unit, "color": {"mode": "thresholds"},
                         "thresholds": {"mode": "absolute", "steps": thresholds}}, "overrides": []},
        "options": {"reduceOptions": {"calcs": [calc], "fields": "", "values": False},
                    "colorMode": "background", "graphMode": "area", "textMode": "value", "justifyMode": "center"},
    }
    if decimals is not None:
        p["fieldConfig"]["defaults"]["decimals"] = decimals
    panels.append(p)

def ts(title, targets, unit, x, y, w=12, h=8, desc="", stack=False, overrides=None, min0=True):
    p = {
        "id": nid(), "type": "timeseries", "title": title, "description": desc, "datasource": DS,
        "gridPos": {"x": x, "y": y, "w": w, "h": h},
        "targets": [target(e, l, chr(65 + i)) for i, (e, l) in enumerate(targets)],
        "fieldConfig": {"defaults": {"unit": unit, "custom": {
            "drawStyle": "line", "lineWidth": 2, "fillOpacity": 12, "gradientMode": "opacity",
            "showPoints": "never", "spanNulls": True,
            "stacking": {"mode": "normal" if stack else "none", "group": "A"}}},
            "overrides": overrides or []},
        "options": {"legend": {"displayMode": "table", "placement": "bottom", "calcs": ["mean", "max"]},
                    "tooltip": {"mode": "multi", "sort": "desc"}},
    }
    if min0:
        p["fieldConfig"]["defaults"]["min"] = 0
    panels.append(p)

def row(title, y):
    panels.append({"id": nid(), "type": "row", "title": title, "collapsed": False,
                   "gridPos": {"x": 0, "y": y, "w": 24, "h": 1}, "panels": []})

def fresh(m):
    return f'({m} and (time() - timestamp({m}) < 15))'

G = lambda c: {"color": c, "value": None}
S = lambda c, v: {"color": c, "value": v}

stat("평균 처리량 (TPS)", f'sum(rate(http_server_requests_seconds_count{{{API}}}[30s]))', "reqps", 0, 5,
     [G("blue")], 0)
stat("평균 p95 응답시간", f'histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{{{API}}}[30s])))',
     "s", 5, 5, [G("green"), S("orange", 0.3), S("red", 1)], 2)
stat("평균 5xx 에러율", f'(sum(rate(http_server_requests_seconds_count{{{API}, status=~"5.."}}[30s])) or vector(0)) / sum(rate(http_server_requests_seconds_count{{{API}}}[30s]))',
     "percentunit", 10, 5, [G("green"), S("orange", 0.01), S("red", 0.05)], 1)
stat("평균 커넥션 획득 대기", 'sum(rate(hikaricp_connections_acquire_seconds_sum[30s])) / (sum(rate(hikaricp_connections_acquire_seconds_count[30s])) > 0)', "s", 15, 5,
     [G("green"), S("orange", 0.05), S("red", 1)], 2, "HikariCP 에서 커넥션 하나를 얻기까지 기다린 평균 시간")
stat("가상 사용자 (k6 VU)", "max(" + fresh("k6_vus") + ")", "short", 20, 4, [G("purple")], 0, "구간 최대", calc="max")

row("API 처리량 · 응답시간", 4)
ts("API별 처리량 (TPS)", [(f'sum by (method, uri) (rate(http_server_requests_seconds_count{{{API}}}[30s]))', "{{method}} {{uri}}")],
   "reqps", 0, 5)
ts("API별 p95 응답시간", [(f'histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket{{{API}}}[30s])))', "{{uri}}")],
   "s", 12, 5)
ts("HTTP 상태 코드별 응답 수", [(f'sum by (status) (rate(http_server_requests_seconds_count{{{API}}}[30s]))', "{{status}}")],
   "reqps", 0, 13, stack=True,
   overrides=[{"matcher": {"id": "byRegexp", "options": "5.."}, "properties": [{"id": "color", "value": {"mode": "fixed", "fixedColor": "red"}}]},
              {"matcher": {"id": "byName", "options": "200"}, "properties": [{"id": "color", "value": {"mode": "fixed", "fixedColor": "green"}}]}])
ts("요청당 SQL 실행 수 (평균)", [('sum by (uri) (rate(app_db_queries_per_request_sum[30s])) / sum by (uri) (rate(app_db_queries_per_request_count[30s]))', "{{uri}}")],
   "short", 12, 13, desc="N+1 문제를 숫자로 확인")

row("DB 커넥션 풀 · 스레드", 21)
ts("HikariCP 커넥션", [("max(" + fresh("hikaricp_connections_active") + ")", "사용 중 (active)"),
                     ("max(" + fresh("hikaricp_connections_idle") + ")", "유휴 (idle)"),
                     ("max(" + fresh("hikaricp_connections_pending") + ")", "대기 스레드 (pending)"),
                     ("max(" + fresh("hikaricp_connections_max") + ")", "최대 (max)")],
   "short", 0, 22,
   overrides=[{"matcher": {"id": "byName", "options": "대기 스레드 (pending)"}, "properties": [{"id": "color", "value": {"mode": "fixed", "fixedColor": "red"}}]},
              {"matcher": {"id": "byName", "options": "최대 (max)"}, "properties": [{"id": "custom.lineStyle", "value": {"fill": "dash", "dash": [10, 10]}}, {"id": "custom.fillOpacity", "value": 0}]}])
ts("커넥션 획득 대기 시간", [("max(" + fresh("hikaricp_connections_acquire_seconds_max") + ")", "최대"),
                      ("sum(rate(hikaricp_connections_acquire_seconds_sum[30s])) / (sum(rate(hikaricp_connections_acquire_seconds_count[30s])) > 0)", "평균")],
   "s", 12, 22)
ts("Tomcat 스레드", [("max(" + fresh("tomcat_threads_busy_threads") + ")", "작업 중 (busy)"),
                   ("max(" + fresh("tomcat_threads_current_threads") + ")", "생성됨 (current)"),
                   ("max(" + fresh("tomcat_threads_config_max_threads") + ")", "최대 (max)")],
   "short", 0, 30)
ts("컨테이너 CPU 사용량 (코어)", [('sum by (name) (rate(container_cpu_usage_seconds_total{name=~"dealrush-(app|mysql|redis|mock-pg)"}[30s]))', "{{name}}")],
   "short", 12, 30, desc="app·mysql 한도는 각각 1.5 코어")

row("MySQL · 부하 생성기", 38)
ts("MySQL InnoDB 행 읽기 (rows/s)", [('rate(mysql_global_status_innodb_row_ops_total{operation="read"}[30s])', "rows read/s")],
   "short", 0, 39, desc="풀스캔이 일어나면 급증")
ts("MySQL 쿼리 · 슬로우 쿼리", [("rate(mysql_global_status_queries[30s])", "queries/s"),
                          ("rate(mysql_global_status_slow_queries[30s])", "slow queries/s (>0.2s)"),
                          ("max(mysql_global_status_threads_running)", "threads running")],
   "short", 12, 39)
ts("k6 클라이언트 관점 응답시간", [("max(" + fresh("k6_http_req_duration_p95") + ")", "p95"), ("max(" + fresh("k6_http_req_duration_p99") + ")", "p99"),
                            ("max(" + fresh("k6_http_req_duration_avg") + ")", "avg")],
   "s", 0, 47)
ts("k6 클라이언트 관점 처리량", [("sum(rate(k6_http_reqs_total[30s]))", "요청/초 (k6)"),
                             ("sum(rate(k6_iterations_total[30s]))", "시나리오 반복/초")],
   "reqps", 12, 47)

dash = {
    "uid": "dealrush", "title": "DealRush 부하 테스트 모니터링", "tags": ["dealrush", "load-test"],
    "timezone": "Asia/Seoul", "schemaVersion": 41, "version": 1, "editable": True,
    "refresh": "5s", "time": {"from": "now-15m", "to": "now"},
    "graphTooltip": 1, "panels": panels, "templating": {"list": []}, "annotations": {"list": []},
}
json.dump(dash, open(sys.argv[1], "w"), ensure_ascii=False, indent=2)
print(len(panels), "panels")
