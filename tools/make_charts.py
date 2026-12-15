"""부하 테스트 결과(summary.csv)로 개선 전/후 비교 차트를 만든다.

사용법:
  python3 tools/summarize_results.py
  PRETENDARD_DIR=<pretendard woff2 폴더> python3 tools/make_charts.py
  → build/charts/*.html 을 만든 뒤 tools/render_html.js 로 docs/images/chart-*.png 렌더링

차트 규칙: 막대는 0에서 시작하는 선형 축, 최종 개선안만 파란색(그 외 회색 = 맥락),
값은 막대 끝에 직접 표기(범례 없음). 너무 작아 안 보이는 막대는 2px 로 표시한다.
"""
import csv
import os
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RESULTS = ROOT / "load-test" / "results"
BUILD = ROOT / "build" / "charts"
IMAGES = ROOT / "docs" / "images"

BLUE = "#257de0"      # 개선 후 (categorical slot 1)
GRAY = "#a3a3a3"      # 개선 전·중간 단계 (맥락)
TEXT = "#191919"
TEXT2 = "#666666"
GRID = "#e6e6e6"


def load():
    return {r["label"]: r for r in csv.DictReader(open(RESULTS / "summary.csv"))}


def fmt(v, unit):
    if unit == "ms":
        if v >= 1000:
            return f"{v / 1000:,.1f}초"
        if v >= 100:
            return f"{v:,.0f}ms"
        return f"{v:,.1f}ms"
    if unit == "tps":
        return f"{v:,.1f}" if v < 100 else f"{v:,.0f}"
    return f"{v:,.0f}{unit}"


def hbar_panel(title, subtitle, rows, unit, width=600, ref=None, ref_label=None):
    """rows: [(label, value, highlight, note)]"""
    has_note = any(note for _, _, _, note in rows)
    label_w, pad_r, bar_h, gap = 150, (200 if has_note else 120), 26, 14
    top = 70
    plot_w = width - label_w - pad_r
    vmax = max(v for _, v, _, _ in rows)
    if ref:
        vmax = max(vmax, ref)
    height = top + len(rows) * (bar_h + gap) + (40 if ref else 20)
    out = [f'<svg width="{width}" height="{height}" viewBox="0 0 {width} {height}" xmlns="http://www.w3.org/2000/svg">',
           f'<text x="0" y="22" class="t">{title}</text>',
           f'<text x="0" y="46" class="s">{subtitle}</text>']
    base_x = label_w
    # 기준선
    out.append(f'<line x1="{base_x}" y1="{top - 8}" x2="{base_x}" y2="{height - (28 if ref else 14)}" stroke="#bdbdbd" stroke-width="1"/>')
    for i, (label, value, hi, note) in enumerate(rows):
        y = top + i * (bar_h + gap)
        w = max(2.0, value / vmax * plot_w)
        color = BLUE if hi else GRAY
        r = min(4, w / 2)
        # 기준선 쪽은 각지고 끝만 둥글게
        out.append(f'<path d="M{base_x},{y} h{w - r} a{r},{r} 0 0 1 {r},{r} v{bar_h - 2 * r} '
                   f'a{r},{r} 0 0 1 -{r},{r} h-{w - r} z" fill="{color}"/>')
        out.append(f'<text x="{base_x - 10}" y="{y + bar_h / 2 + 5}" class="l" text-anchor="end">{label}</text>')
        val = fmt(value, unit)
        weight = "v b" if hi else "v"
        out.append(f'<text x="{base_x + w + 8}" y="{y + bar_h / 2 + 5}" class="{weight}">{val}'
                   + (f'<tspan class="n"> {note}</tspan>' if note else "") + '</text>')
    if ref:
        x = base_x + ref / vmax * plot_w
        out.append(f'<line x1="{x}" y1="{top - 8}" x2="{x}" y2="{height - 28}" stroke="{TEXT}" stroke-width="1.5" stroke-dasharray="5 4"/>')
        out.append(f'<text x="{x}" y="{height - 8}" class="n" text-anchor="middle">{ref_label}</text>')
    out.append("</svg>")
    return "\n".join(out)


def figure(name, panels):
    return f'<div class="figure" data-name="{name}">' + "".join(f'<div class="panel">{p}</div>' for p in panels) + "</div>"


def page(figures):
    font_dir = os.environ.get("PRETENDARD_DIR", "")
    font_face = ""
    if font_dir:
        font_face = "".join(
            f"@font-face{{font-family:'Pretendard';font-weight:{w};src:url('file://{font_dir}/Pretendard-{n}.woff2') format('woff2');}}"
            for w, n in ((400, "Regular"), (500, "Medium"), (600, "SemiBold"), (700, "Bold")))
    return f"""<!DOCTYPE html><html lang="ko"><head><meta charset="utf-8"><style>
{font_face}
body {{ margin:0; background:#fff; font-family:'Pretendard','WenQuanYi Zen Hei',sans-serif; }}
.figure {{ display:inline-flex; gap:48px; padding:28px 32px 20px; background:#fff; }}
.t {{ font-size:19px; font-weight:700; fill:{TEXT}; }}
.s {{ font-size:14px; font-weight:400; fill:{TEXT2}; }}
.l {{ font-size:15px; font-weight:500; fill:{TEXT}; }}
.v {{ font-size:15px; font-weight:500; fill:{TEXT}; }}
.b {{ font-weight:700; }}
.n {{ font-size:13px; font-weight:400; fill:{TEXT2}; }}
</style></head><body>{''.join(figures)}</body></html>"""


def main():
    d = load()
    f = lambda label, key: float(d[label][key])
    figs = []

    figs.append(figure("product-list", [
        hbar_panel("처리량 (TPS)", "상품 목록 · 50 VU · 높을수록 좋음", [
            ("개선 전", f("01-product-list-v1-baseline", "tps"), False, ""),
            ("+ 인덱스", f("05-product-list-v1-index", "tps"), False, ""),
            ("+ DTO·커서 (v2)", f("07-product-list-v2", "tps"), True, ""),
        ], "tps"),
        hbar_panel("p95 응답시간", "낮을수록 좋음", [
            ("개선 전", f("01-product-list-v1-baseline", "p95_ms"), False, ""),
            ("+ 인덱스", f("05-product-list-v1-index", "p95_ms"), False, ""),
            ("+ DTO·커서 (v2)", f("07-product-list-v2", "p95_ms"), True, ""),
        ], "ms"),
    ]))

    figs.append(figure("popular", [
        hbar_panel("처리량 (TPS)", "인기 상품 TOP 10 · 50 VU · 높을수록 좋음", [
            ("개선 전", f("02-popular-v1-baseline", "tps"), False, ""),
            ("+ 커버링 인덱스", f("06-popular-v1-index", "tps"), False, ""),
            ("+ Redis 캐시 (v2)", f("08-popular-v2-cache", "tps"), True, ""),
        ], "tps"),
        hbar_panel("p95 응답시간", "낮을수록 좋음", [
            ("개선 전", f("02-popular-v1-baseline", "p95_ms"), False, ""),
            ("+ 커버링 인덱스", f("06-popular-v1-index", "p95_ms"), False, ""),
            ("+ Redis 캐시 (v2)", f("08-popular-v2-cache", "p95_ms"), True, ""),
        ], "ms"),
    ]))

    figs.append(figure("coupon", [
        hbar_panel("발급된 쿠폰 수", "한도 1,000장 · 5,000명 × 2회 클릭", [
            ("개선 전 (v1)", f("03-coupon-v1-baseline", "coupon_issued"), False, "· 중복 " + f'{int(f("03-coupon-v1-baseline", "coupon_duplicated")):,}'),
            ("+ UNIQUE 제약", f("09-coupon-v1-unique", "coupon_issued"), False, "· 에러 10.4%"),
            ("비관적 락 (v2)", f("10-coupon-v2-lock", "coupon_issued"), True, "· 정확"),
            ("Redis Lua (v3)", f("11-coupon-v3-redis", "coupon_issued"), True, "· 정확"),
        ], "장", ref=1000, ref_label="한도 1,000"),
        hbar_panel("처리량 (TPS)", "20,000명 × 2회 클릭 · 높을수록 좋음", [
            ("비관적 락 (v2)", f("12-coupon-v2-lock-20k", "tps"), False, f'· p95 {f("12-coupon-v2-lock-20k", "p95_ms"):,.0f}ms'),
            ("Redis Lua (v3)", f("13-coupon-v3-redis-20k", "tps"), True, f'· p95 {f("13-coupon-v3-redis-20k", "p95_ms"):,.0f}ms'),
        ], "tps"),
    ]))

    figs.append(figure("order", [
        hbar_panel("상품 상세 API p95", "주문 30건/s 와 함께 흐른 조회 100건/s · 낮을수록 좋음", [
            ("개선 전 (v1)", f("04-order-v1-baseline", "browse_p95_ms"), False, ""),
            ("트랜잭션 분리", f("14-order-v2-osiv-on", "browse_p95_ms"), False, "· OSIV 켜짐"),
            ("+ OSIV 끔 (v2)", f("15-order-v2-osiv-off", "browse_p95_ms"), True, ""),
        ], "ms"),
        hbar_panel("주문 API p95", "외부 PG 응답 300~700ms 포함 · 낮을수록 좋음", [
            ("개선 전 (v1)", f("04-order-v1-baseline", "orders_p95_ms"), False, f'· 유실 {int(f("04-order-v1-baseline", "dropped")):,}건'),
            ("트랜잭션 분리", f("14-order-v2-osiv-on", "orders_p95_ms"), False, f'· 유실 {int(f("14-order-v2-osiv-on", "dropped")):,}건'),
            ("+ OSIV 끔 (v2)", f("15-order-v2-osiv-off", "orders_p95_ms"), True, "· 유실 0건"),
        ], "ms"),
    ]))

    BUILD.mkdir(parents=True, exist_ok=True)
    html = BUILD / "charts.html"
    html.write_text(page(figs))
    subprocess.run(["node", str(ROOT / "tools" / "render_html.js"), str(html), str(IMAGES / "chart.png"), ".figure", "1400"],
                   check=True, env={**os.environ})
    print("rendered:", sorted(p.name for p in IMAGES.glob("chart-*.png")))


if __name__ == "__main__":
    main()
