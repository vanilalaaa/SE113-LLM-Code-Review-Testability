"""Ghi một dòng results/behavior.csv từ báo cáo JUnit XML của Gradle (measure_refactor.sh gọi).

    python -I research/harness/record_behavior.py <id> <condition> <yes|no: biên dịch> <thư mục test-results>

Không biên dịch được thì để trống số test. Test bị skip không tính vào tests_total.
"""

from __future__ import annotations

import csv
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

CSV = Path(__file__).resolve().parents[1] / "results" / "behavior.csv"
FIELDS = ["id", "condition", "compiles", "tests_passed", "tests_total", "error"]


def summarize(results: Path) -> tuple[int, int, list[str]]:
    """(số test pass, số test đã chạy, mô tả test trượt)."""
    passed, total, failed = 0, 0, []
    for xml in sorted(results.glob("TEST-*.xml")):
        for case in ET.parse(xml).getroot().iter("testcase"):
            if case.find("skipped") is not None:
                continue
            total += 1
            bad = case.find("failure")
            bad = case.find("error") if bad is None else bad
            if bad is None:
                passed += 1
            else:
                message = " ".join((bad.get("message") or "").split())[:120]
                failed.append(f"{case.get('name')}: {message}")
    return passed, total, failed


def main() -> int:
    for stream in (sys.stdout, sys.stderr):  # console Windows mặc định cp1252
        stream.reconfigure(encoding="utf-8", errors="replace")
    sid, cond, compiles, results = sys.argv[1:5]
    row = {"id": sid, "condition": cond, "compiles": compiles, "tests_passed": "", "tests_total": "", "error": ""}
    if compiles == "yes":
        passed, total, failed = summarize(Path(results))
        if total:
            row.update(tests_passed=passed, tests_total=total, error=" | ".join(failed))
        else:
            row["error"] = "no test report"
    else:
        row["error"] = "compile error"
    rows = []
    if CSV.exists():
        with CSV.open(encoding="utf-8", newline="") as fh:
            rows = [r for r in csv.DictReader(fh) if (r["id"], r["condition"]) != (sid, cond)]
    rows = sorted(rows + [row], key=lambda r: r["id"])  # sắp ổn định: giữ thứ tự cũ trong mỗi lớp
    with CSV.open("w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=FIELDS, lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    print(f"  hành vi {sid} {cond}: biên dịch={compiles}, test {row['tests_passed']}/{row['tests_total']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
