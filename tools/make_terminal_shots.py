"""분석 근거가 되는 명령과 실제 출력을 터미널 모양 이미지로 남긴다.

명령은 저장소 루트에서 실제로 실행하고 그 출력을 그대로 그린다 (앱이 떠 있어야 하는 명령 포함).
사용법: PRETENDARD_DIR=<woff2 폴더> python3 tools/make_terminal_shots.py
"""
import html
import os
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
BUILD = ROOT / "build" / "terminal"
IMAGES = ROOT / "docs" / "images"
R = "load-test/results"

SHOTS = {
    "n-plus-1": ("상품 목록 v1 — 요청 1번에 SQL 23개 (N+1)", [
        'curl -s -D - -o /dev/null "localhost:8080/api/v1/products?categoryId=3&page=0&size=20" | grep X-Query-Count',
        f"cut -c1-118 {R}/explain/01-product-list-v1-n-plus-1-sql.txt | head -6",
        f"grep -c 'from seller' {R}/explain/01-product-list-v1-n-plus-1-sql.txt",
        'curl -s -D - -o /dev/null "localhost:8080/api/v2/products?categoryId=3&size=20" | grep X-Query-Count',
    ]),
    "explain-product": ("상품 목록 쿼리 실행 계획 — 인덱스 추가 전/후", [
        f"sed -n '3p;5p' {R}/explain/01-product-list-v1-no-index.txt",
        f"grep -E 'actual time' {R}/explain/01-product-list-v1-no-index.txt | head -4",
        f"sed -n '3p;5p' {R}/explain/05-product-list-v1-with-index.txt",
        f"grep -E 'actual time' {R}/explain/05-product-list-v1-with-index.txt | head -2",
    ]),
    "coupon-v1": ("선착순 쿠폰 v1 — 1,000장 한도에 6,088장 발급", [
        f"grep -E 'coupon_|http_reqs' {R}/03-coupon-v1-baseline.txt",
        f"python3 -m json.tool {R}/03-coupon-v1-baseline.stats.json",
    ]),
    "coupon-v3": ("선착순 쿠폰 v3 (Redis Lua) — 정확히 1,000장", [
        f"grep -E 'coupon_|http_reqs|p\\(95\\)=' {R}/13-coupon-v3-redis-20k.txt | grep -v expected",
        f"python3 -m json.tool {R}/13-coupon-v3-redis-20k.stats.json",
    ]),
    "stampede": ("인기 상품 캐시 — 캐시를 비운 직후 동시 요청 200개", [
        f"cat {R}/08-popular-v2-stampede-check.txt",
    ]),
    "order-osiv": ("주문 v2 — 트랜잭션만 나눴을 때(OSIV 켜짐) vs OSIV 끔", [
        f"grep -E '\\{{ scenario:(browse|orders) \\}}\\.+: avg' {R}/14-order-v2-osiv-on.txt",
        f"grep -E '\\{{ scenario:(browse|orders) \\}}\\.+: avg' {R}/15-order-v2-osiv-off.txt",
    ]),
}


def run(cmd):
    out = subprocess.run(cmd, shell=True, cwd=ROOT, capture_output=True, text=True)
    return (out.stdout + out.stderr).rstrip("\n")


def render_block(title, commands):
    lines = []
    for cmd in commands:
        lines.append(f'<span class="p">$</span> <span class="c">{html.escape(cmd)}</span>')
        output = run(cmd)
        if output:
            lines.append(html.escape(output))
    body = "\n".join(lines)
    return (f'<div class="figure"><div class="bar"><i></i><i></i><i></i><span>{html.escape(title)}</span></div>'
            f'<pre>{body}</pre></div>')


def page(block):
    font_dir = os.environ.get("PRETENDARD_DIR", "")
    face = (f"@font-face{{font-family:'Pretendard';src:url('file://{font_dir}/Pretendard-Medium.woff2') format('woff2');}}"
            if font_dir else "")
    return f"""<!DOCTYPE html><html lang="ko"><head><meta charset="utf-8"><style>
{face}
body {{ margin:0; background:#fff; }}
.figure {{ display:inline-block; margin:16px; border-radius:10px; overflow:hidden; background:#1e1f24;
          box-shadow:0 6px 24px rgba(0,0,0,.18); }}
.bar {{ height:34px; background:#2b2d33; display:flex; align-items:center; gap:8px; padding:0 14px;
       font:600 13px 'Pretendard',sans-serif; color:#c9ccd3; }}
.bar i {{ width:12px; height:12px; border-radius:50%; background:#ff5f57; display:inline-block; }}
.bar i:nth-child(2) {{ background:#febc2e; }} .bar i:nth-child(3) {{ background:#28c840; margin-right:8px; }}
pre {{ margin:0; padding:16px 20px 18px; color:#e6e6e6; font:13.5px/1.55 'JetBrains Mono','Pretendard',monospace;
      white-space:pre; }}
.p {{ color:#7ee787; }} .c {{ color:#79c0ff; }}
</style></head><body>{block}</body></html>"""


def main():
    BUILD.mkdir(parents=True, exist_ok=True)
    for name, (title, commands) in SHOTS.items():
        path = BUILD / f"{name}.html"
        path.write_text(page(render_block(title, commands)))
        subprocess.run(["node", str(ROOT / "tools" / "render_html.js"), str(path),
                        str(IMAGES / f"term-{name}.png"), ".figure", "2400"], check=True)
        print("rendered term-%s.png" % name)


if __name__ == "__main__":
    main()
