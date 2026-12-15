"""load-test/results/*.json (k6 --summary-export) 을 표 하나로 모은다.
사용법: python3 tools/summarize_results.py  → load-test/results/summary.csv, summary.md
"""
import csv
import json
from pathlib import Path

RESULTS = Path(__file__).resolve().parent.parent / "load-test" / "results"


def ms(v):
    return round(v, 2) if v is not None else None


def main():
    runs = {r["label"]: r for r in csv.DictReader(open(RESULTS / "runs.csv"))}
    rows = []
    for label, run in runs.items():
        data = json.load(open(RESULTS / f"{label}.json"))["metrics"]
        dur = data["http_req_duration"]
        row = {
            "label": label,
            "scenario": run["scenario"],
            "env": run["env"],
            "requests": data["http_reqs"]["count"],
            "tps": round(data["http_reqs"]["rate"], 1),
            "avg_ms": ms(dur["avg"]),
            "p95_ms": ms(dur["p(95)"]),
            "p99_ms": ms(dur["p(99)"]),
            "error_rate": round(data["http_req_failed"]["value"] * 100, 2),
            "dropped": data.get("dropped_iterations", {}).get("count", 0),
        }
        for sc in ("browse", "orders"):
            key = f"http_req_duration{{scenario:{sc}}}"
            if key in data:
                row[f"{sc}_p95_ms"] = ms(data[key]["p(95)"])
                row[f"{sc}_error_rate"] = round(data[f"http_req_failed{{scenario:{sc}}}"]["value"] * 100, 2)
        stats = RESULTS / f"{label}.stats.json"
        if stats.exists():
            s = json.load(open(stats))
            row["coupon_issued"] = s["issuedRows"]
            row["coupon_limit"] = s["totalQuantity"]
            row["coupon_duplicated"] = s["duplicatedIssues"]
        rows.append(row)

    fields = []
    for r in rows:
        for k in r:
            if k not in fields:
                fields.append(k)
    with open(RESULTS / "summary.csv", "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        w.writerows(rows)

    md = ["| 테스트 | 요청 수 | TPS | 평균 | p95 | p99 | 에러율 | 비고 |", "|---|---:|---:|---:|---:|---:|---:|---|"]
    for r in rows:
        note = []
        if "coupon_issued" in r:
            note.append(f"발급 {r['coupon_issued']:,}/{r['coupon_limit']:,}, 중복 {r['coupon_duplicated']:,}")
        if "browse_p95_ms" in r:
            note.append(f"조회 p95 {r['browse_p95_ms']:,}ms, 주문 p95 {r['orders_p95_ms']:,}ms, 주문 실패 {r['orders_error_rate']}%")
        if r["dropped"]:
            note.append(f"유실 {r['dropped']:,}")
        md.append(f"| {r['label']} | {r['requests']:,} | {r['tps']:,} | {r['avg_ms']:,}ms | {r['p95_ms']:,}ms | "
                  f"{r['p99_ms']:,}ms | {r['error_rate']}% | {'; '.join(note)} |")
    (RESULTS / "summary.md").write_text("\n".join(md) + "\n")
    print("\n".join(md))


if __name__ == "__main__":
    main()
