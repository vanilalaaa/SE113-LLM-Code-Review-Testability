#!/usr/bin/env python3
"""Thu thập baseline (JaCoCo + PIT) cho các lớp trong research/subjects/classes.csv.

Chỉ dùng thư viện chuẩn. Chạy từ thư mục gốc repo:
    python research/scripts/collect_baseline.py [--condition original] [--commit ABC] [--out research/results/metrics_gradle_pit.csv]
"""
import argparse, csv, datetime, subprocess, sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JACOCO = ROOT / "backend/build/reports/jacoco/test/jacocoTestReport.xml"
PIT = ROOT / "backend/build/reports/pitest/mutations.xml"
CLASSES = ROOT / "research/subjects/classes.csv"
DETECTED = {"KILLED", "TIMED_OUT", "MEMORY_ERROR"}  # PIT tính các trạng thái này là "detected"


def outer(name: str) -> str:
    return name.split("$", 1)[0]


def read_jacoco():
    """{fqn: {'line': (missed, covered), 'branch': (missed, covered)}}, gộp lớp lồng nhau."""
    acc = defaultdict(lambda: {"LINE": [0, 0], "BRANCH": [0, 0]})
    root = ET.parse(JACOCO).getroot()
    for cls in root.iter("class"):
        fqn = outer(cls.get("name").replace("/", "."))
        for c in cls.findall("counter"):
            t = c.get("type")
            if t in ("LINE", "BRANCH"):
                acc[fqn][t][0] += int(c.get("missed"))
                acc[fqn][t][1] += int(c.get("covered"))
    return acc


def read_pit():
    acc = defaultdict(lambda: defaultdict(int))
    for m in ET.parse(PIT).getroot().iter("mutation"):
        fqn = outer(m.findtext("mutatedClass"))
        st = m.get("status")
        acc[fqn]["total"] += 1
        acc[fqn][st] += 1
        if st in DETECTED:
            acc[fqn]["killed"] += 1
    return acc


def pct(num, den):
    return "" if den == 0 else f"{num / den:.4f}"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    ap = argparse.ArgumentParser()
    ap.add_argument("--condition", default="original")
    ap.add_argument("--commit", default=None)
    ap.add_argument("--out", default=str(ROOT / "research/results/metrics_gradle_pit.csv"))
    a = ap.parse_args()
    commit = a.commit or subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, text=True).strip()
    today = datetime.date.today().isoformat()
    jc, pit = read_jacoco(), read_pit()
    rows, tot = [], defaultdict(int)
    with open(CLASSES, encoding="utf-8", newline="") as f:
        subjects = list(csv.DictReader(f))
    for s in subjects:
        fqn = s["fqn"]
        if fqn not in jc:
            sys.exit(f"JaCoCo không có lớp {fqn}")
        lm, lc = jc[fqn]["LINE"]; bm, bc = jc[fqn]["BRANCH"]
        p = pit.get(fqn, {})
        total, killed, nocov = p.get("total", 0), p.get("killed", 0), p.get("NO_COVERAGE", 0)
        for k, v in (("total", total), ("killed", killed), ("nocov", nocov), ("surv", p.get("SURVIVED", 0))):
            tot[k] += v
        rows.append({
            "id": s["id"], "class": s["class"], "condition": a.condition,
            "line_cov": pct(lc, lm + lc), "branch_cov": pct(bc, bm + bc),
            "mutation_score": pct(killed, total), "test_strength": pct(killed, total - nocov),
            "killed": killed, "total": total, "commit": commit, "date": today,
        })
        print(f"{s['class']:24} line={pct(lc, lm+lc):>7} branch={pct(bc, bm+bc):>7} "
              f"killed={killed:>3} surv={p.get('SURVIVED',0):>3} nocov={nocov:>3} total={total:>3} "
              f"MS={pct(killed,total):>7} TS={pct(killed,total-nocov):>7}")
    cols = ["id","class","condition","line_cov","branch_cov","mutation_score","test_strength","killed","total","commit","date"]
    with open(a.out, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=cols); w.writeheader(); w.writerows(rows)
    print(f"\nTỔNG 5 lớp: killed={tot['killed']} survived={tot['surv']} no_cov={tot['nocov']} total={tot['total']} "
          f"MS={pct(tot['killed'],tot['total'])} TS={pct(tot['killed'],tot['total']-tot['nocov'])}")
    all_t = sum(v["total"] for v in pit.values())
    print(f"TIMED_OUT (tính là killed): {sum(v.get('TIMED_OUT',0) for v in pit.values())}, MEMORY_ERROR: {sum(v.get('MEMORY_ERROR',0) for v in pit.values())}")
    print(f"(mutations.xml tổng mọi lớp: {all_t} mutation, {len(pit)} lớp)")
    print(f"Đã ghi {a.out}")


if __name__ == "__main__":
    main()
