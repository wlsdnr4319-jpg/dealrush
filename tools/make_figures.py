"""README·포트폴리오용 그림(아키텍처, 결과 요약 카드)을 만든다.

사용법:
  PRETENDARD_DIR=<pretendard woff2 폴더> python3 tools/make_figures.py
  → build/figures/figures.html 을 만든 뒤 tools/render_html.js 로
    docs/images/fig-architecture.png, docs/images/fig-summary.png 렌더링
"""
import os
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build" / "figures"
IMAGES = ROOT / "docs" / "images"

BLUE = "#257de0"
TEXT = "#191919"
TEXT2 = "#666666"
LINE = "#bdbdbd"


def box(x, y, w, h, title, lines, accent=False, dashed=False):
    stroke = BLUE if accent else "#d4d4d4"
    sw = 2 if accent else 1
    dash = ' stroke-dasharray="5 4"' if dashed else ""
    out = [f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="10" fill="#fff" stroke="{stroke}" stroke-width="{sw}"{dash}/>',
           f'<text x="{x + 16}" y="{y + 28}" class="bt">{title}</text>']
    for i, line in enumerate(lines):
        out.append(f'<text x="{x + 16}" y="{y + 52 + i * 21}" class="bl">{line}</text>')
    return "\n".join(out)


def arrow(x1, y1, x2, y2, label=None, lx=None, ly=None, color=TEXT2, dashed=False, anchor="middle"):
    dash = ' stroke-dasharray="5 4"' if dashed else ""
    marker = "ah" if color == TEXT2 else "ahl"
    out = [f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="1.5"{dash} marker-end="url(#{marker})"/>']
    if label:
        lx = (x1 + x2) / 2 if lx is None else lx
        ly = (y1 + y2) / 2 - 8 if ly is None else ly
        out.append(f'<text x="{lx}" y="{ly}" class="al" text-anchor="{anchor}">{label}</text>')
    return "\n".join(out)


def polyline(points, label=None, lx=0, ly=0, anchor="start"):
    pts = " ".join(f"{x},{y}" for x, y in points)
    out = [f'<polyline points="{pts}" fill="none" stroke="#9e9e9e" stroke-width="1.5" stroke-dasharray="5 4" marker-end="url(#ahl)"/>']
    if label:
        out.append(f'<text x="{lx}" y="{ly}" class="al" text-anchor="{anchor}">{label}</text>')
    return "\n".join(out)


def architecture():
    W, H = 1120, 640
    s = [f'<svg width="{W}" height="{H}" viewBox="0 0 {W} {H}" xmlns="http://www.w3.org/2000/svg">',
         f'''<defs>
<marker id="ah" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="{TEXT2}"/></marker>
<marker id="ahl" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse"><path d="M0,0 L10,5 L0,10 z" fill="#9e9e9e"/></marker>
</defs>''',
         '<text x="0" y="24" class="t">DealRush 부하 테스트 환경</text>',
         '<text x="0" y="50" class="s">Docker Compose 한 대(4 vCPU)에서 컨테이너별 CPU·메모리를 제한해 병목이 드러나게 구성</text>']

    # 서비스 영역
    s.append(box(0, 110, 210, 140, "k6 부하 생성기", ["시나리오 4종", "VU 고정 / 도착률 고정", "Docker 컨테이너로 실행"]))
    s.append(box(300, 90, 330, 210, "DealRush API", ["Spring Boot 4.1 · Java 21", "JPA(Hibernate 7) · Flyway", ":8080 서비스 API (Tomcat 200)", ":8081 Actuator (관리 포트 분리)", "HikariCP 커넥션 10개", "1.5 vCPU · 1 GB",
                                                  "개선 전(v1)·후(v2/v3) API 공존"], accent=True))
    s.append(box(760, 70, 360, 90, "MySQL 8.4", ["상품 100만 · 주문 200만 건", "1.5 vCPU · 2 GB (버퍼 풀 512 MB)"]))
    s.append(box(760, 175, 360, 70, "Redis 7.4", ["인기 상품 캐시 · 쿠폰 발급(Lua 스크립트)"]))
    s.append(box(760, 260, 360, 70, "Mock PG (Node.js)", ["결제 승인 응답 300~700ms 지연"]))

    s.append(arrow(210, 180, 300, 180, "HTTP"))
    s.append(arrow(630, 115, 760, 115, "JDBC"))
    s.append(arrow(630, 210, 760, 210, "Lettuce"))
    s.append(arrow(630, 295, 760, 295, "HTTP"))

    # 모니터링 영역 (화살표 = 지표가 흐르는 방향)
    s.append(f'<rect x="0" y="400" width="{W}" height="230" rx="12" fill="#f7f7f7" stroke="none"/>')
    s.append('<text x="20" y="432" class="sec">모니터링</text>')
    s.append(box(20, 455, 230, 150, "Grafana 12.2", ["대시보드 20개 패널", "(JSON 프로비저닝)"]))
    s.append(box(330, 455, 300, 150, "Prometheus 3.5", ["5초 간격 수집", "k6 결과 remote write 수신"]))
    s.append(box(760, 455, 360, 70, "mysqld-exporter", ["MySQL 쿼리 수 · 읽은 행 수"]))
    s.append(box(760, 535, 360, 70, "container-exporter", ["컨테이너 CPU·메모리 (cgroup 직접 수집)"]))

    s.append(arrow(330, 530, 250, 530, "PromQL", color="#9e9e9e"))
    s.append(arrow(760, 490, 630, 490, color="#9e9e9e"))
    s.append(arrow(760, 570, 630, 570, color="#9e9e9e"))
    s.append(polyline([(560, 300), (560, 455)], "앱 지표 (:8081)", 570, 382))
    s.append(polyline([(105, 250), (105, 370), (400, 370), (400, 455)], "k6 결과 (remote write)", 115, 360))
    s.append("</svg>")
    return f'<div class="figure" data-name="architecture">{"".join(s)}</div>'


TILES = [
    ("상품 목록 API", "TPS", "2.15", "1,826", "약 850배",
     "복합 인덱스 · DTO 조인(N+1 제거)<br>커서 페이징"),
    ("인기 상품 API", "TPS", "1.8", "7,025", "약 3,900배",
     "커버링 인덱스 · Redis 캐시<br>캐시 스탬피드 방지 락"),
    ("선착순 쿠폰 1,000장", "발급 수", "6,088장", "1,000장", "초과 발급 0",
     "Redis Lua 원자 연산<br>비관적 락 대비 TPS 2.8배"),
    ("주문 폭주 중 상품 조회", "p95", "31.5초", "4.2ms", "요청 유실 3,856 → 0",
     "외부 결제 호출을 트랜잭션 밖으로<br>OSIV 끔 · 타임아웃 + 보상 처리"),
]


def summary():
    tiles = []
    for name, metric, before, after, gain, how in TILES:
        tiles.append(f'''<div class="tile">
  <div class="tn">{name}</div>
  <div class="tm">{metric}</div>
  <div class="row"><span class="before">{before}</span><span class="arr">→</span><span class="after">{after}</span></div>
  <div class="gain">{gain}</div>
  <div class="how">{how}</div>
</div>''')
    return f'''<div class="figure card" data-name="summary">
<div class="head">
  <div class="t2">DealRush · 타임딜 커머스 API 성능 개선</div>
  <div class="s2">k6로 부하를 직접 걸어 병목 4가지를 찾고, 고친 뒤 같은 조건에서 다시 측정한 결과</div>
</div>
<div class="tiles">{"".join(tiles)}</div>
<div class="foot">Spring Boot 4.1 · Java 21 · MySQL 8.4 · Redis 7.4 · k6 · Prometheus · Grafana · Docker Compose</div>
</div>'''


def main():
    BUILD.mkdir(parents=True, exist_ok=True)
    font_dir = os.environ.get("PRETENDARD_DIR", "")
    font_face = ""
    if font_dir:
        font_face = "".join(
            f"@font-face{{font-family:'Pretendard';font-weight:{w};src:url('file://{font_dir}/Pretendard-{n}.woff2') format('woff2');}}"
            for w, n in [(400, "Regular"), (500, "Medium"), (600, "SemiBold"), (700, "Bold")])
    html = f"""<!doctype html><html><head><meta charset="utf-8"><style>
{font_face}
body {{ margin:0; background:#fff; font-family:'Pretendard','WenQuanYi Zen Hei',sans-serif; color:{TEXT}; }}
.figure {{ display:inline-block; padding:32px 36px; background:#fff; vertical-align:top; }}
.t {{ font-size:22px; font-weight:700; fill:{TEXT}; }}
.s {{ font-size:15px; fill:{TEXT2}; }}
.sec {{ font-size:15px; font-weight:600; fill:{TEXT2}; }}
.bt {{ font-size:16px; font-weight:700; fill:{TEXT}; }}
.bl {{ font-size:14px; fill:#444; }}
.al {{ font-size:13px; fill:{TEXT2}; }}
.card {{ width:1120px; }}
.head {{ margin-bottom:24px; }}
.t2 {{ font-size:26px; font-weight:700; letter-spacing:-0.3px; }}
.s2 {{ font-size:16px; color:{TEXT2}; margin-top:8px; }}
.tiles {{ display:grid; grid-template-columns:repeat(4, 1fr); gap:14px; }}
.tile {{ border:1px solid #e3e3e3; border-radius:12px; padding:20px 18px 18px; }}
.tn {{ font-size:16px; font-weight:700; }}
.tm {{ font-size:13px; color:{TEXT2}; margin-top:4px; }}
.row {{ display:flex; align-items:baseline; gap:8px; margin-top:14px; white-space:nowrap; }}
.before {{ font-size:17px; color:#8a8a8a; font-weight:500; }}
.arr {{ font-size:15px; color:#8a8a8a; }}
.after {{ font-size:30px; font-weight:700; color:{TEXT}; letter-spacing:-0.5px; }}
.gain {{ display:inline-block; margin-top:10px; font-size:14px; font-weight:600; color:{BLUE}; }}
.how {{ font-size:13px; color:#444; margin-top:12px; line-height:1.55; border-top:1px solid #eee; padding-top:10px; }}
.foot {{ font-size:13px; color:{TEXT2}; margin-top:18px; }}
</style></head><body>{architecture()}<br>{summary()}</body></html>"""
    src = BUILD / "figures.html"
    src.write_text(html)
    subprocess.run(["node", str(ROOT / "tools" / "render_html.js"), str(src),
                    str(IMAGES / "fig.png"), ".figure", "1300"], check=True)
    print("done:", sorted(p.name for p in IMAGES.glob("fig-*.png")))


if __name__ == "__main__":
    main()
