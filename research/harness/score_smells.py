"""Chấm smell LLM báo so với nhãn thủ công (RESEARCH_GUIDE mục 5, bước 5) và đo đồng thuận nhãn (bước 1).

Chỉ dùng thư viện chuẩn. Chạy từ gốc repo:

    python -I research/harness/score_smells.py score       # -> research/results/smells.csv (+ smells_detail.csv)
    python -I research/harness/score_smells.py agreement   # -> research/results/label_agreement.csv

Quy tắc khớp (mục 5):
  - TP: cùng NHÓM smell (Controllability / Observability / Complexity) và lệch dòng <= 3.
  - FP: LLM báo mà nhãn không có. Finding có line = -1 (không có vị trí) luôn là FP.
  - FN: nhãn có mà LLM bỏ sót.
  Mỗi nhãn chỉ khớp tối đa 1 finding (khớp 1-1, ưu tiên cặp lệch dòng ít nhất).
  Nhãn có "is_smell": false là ghi chú, không tính vào ground truth.

Nguồn findings của LLM cho lớp <id>, điều kiện <C>:
  research/llm/outputs/<id>_<C>_mapped.json nếu có (bắt buộc cho C1: danh sách thay đổi đã ánh xạ tay),
  ngược lại research/llm/outputs/<id>_<C>.json (đầu ra C2 theo output_schema.json).
  Cả hai dạng: {"findings": [{"smell": ..., "line": ..., "reason": ...}, ...]}, hoặc file bọc của
  research/llm/run_llm_review.py ({"status": "OK", "parsed": {"findings": [...]}, ...}). File bọc có status
  khác OK (API_ERROR, INVALID_OUTPUT, DRY_RUN) thì bỏ qua lớp đó và ghi INVALID_OUTPUT vào detail.
  Nhóm lấy từ "smell", thiếu thì từ "code" (CTL-x/OBS-x/CPX-x).
  Finding mà "smell" không quy về được nhóm nào (C1: thay đổi ngoài rubric) thì bỏ qua, ghi vào detail.
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import sys
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESEARCH = ROOT / "research"
TOLERANCE = 3
GROUPS = ("Controllability", "Observability", "Complexity")
CONDITIONS = ("C1", "C2")


def to_group(smell: str | None) -> str | None:
    """Quy mã (CTL-2) hoặc tên nhóm (Controllability, "Complexity & Coupling") về 1 trong 3 nhóm."""
    if not smell:
        return None
    s = smell.strip().upper()
    if re.match(r"^CTL\b|^CTL-", s) or s.startswith("CONTROLLAB"):
        return "Controllability"
    if re.match(r"^OBS\b|^OBS-", s) or s.startswith("OBSERVAB"):
        return "Observability"
    if re.match(r"^CPX\b|^CPX-", s) or s.startswith("COMPLEX"):
        return "Complexity"
    return None


@dataclass(frozen=True)
class Item:
    group: str
    line: int
    raw: str
    reason: str = ""


def load_labels(path: Path) -> list[Item]:
    data = json.loads(path.read_text(encoding="utf-8"))
    out = []
    for s in data.get("smells", []):
        if s.get("is_smell", True) is False:
            continue
        g = to_group(s.get("code"))
        if g is None:
            raise ValueError(f"{path}: mã smell không hợp lệ: {s.get('code')!r}")
        out.append(Item(g, int(s["line"]), s["code"], s.get("reason", "")))
    return out


class LlmOutputError(Exception):
    """File output LLM không chấm được (gọi API lỗi, JSON sai schema, mới chạy khô)."""


def load_findings(path: Path) -> tuple[list[Item], list[dict]]:
    data = json.loads(path.read_text(encoding="utf-8"))
    # File của run_llm_review.py bọc kết quả: {"meta", "status", "raw", "parsed": {"findings": ...}, "errors"}.
    # Chỉ chấm khi status = OK; output lỗi không được coi là "LLM không báo smell nào" (FN giả).
    if "status" in data or "parsed" in data:
        status = data.get("status", "OK")
        if status != "OK" or not isinstance(data.get("parsed"), dict):
            raise LlmOutputError(f"{path.name}: status={status}, errors={data.get('errors', [])}")
        data = data["parsed"]
    kept, skipped = [], []
    for f in data.get("findings", []):
        g = to_group(f.get("smell")) or to_group(f.get("code"))
        if g is None:
            skipped.append(f)
            continue
        line = f.get("line")
        kept.append(Item(g, -1 if line is None else int(line), f.get("smell", ""), f.get("reason", "")))
    return kept, skipped


def match(truth: list[Item], pred: list[Item], tol: int = TOLERANCE):
    """Khớp 1-1 tham lam theo độ lệch dòng tăng dần. Trả (cặp TP, FP còn lại, FN còn lại)."""
    cands = []
    for i, t in enumerate(truth):
        for j, p in enumerate(pred):
            if p.group == t.group and p.line >= 0 and abs(p.line - t.line) <= tol:
                cands.append((abs(p.line - t.line), i, j))
    cands.sort()
    used_t, used_p, pairs = set(), set(), []
    for _, i, j in cands:
        if i not in used_t and j not in used_p:
            used_t.add(i)
            used_p.add(j)
            pairs.append((truth[i], pred[j]))
    fp = [p for j, p in enumerate(pred) if j not in used_p]
    fn = [t for i, t in enumerate(truth) if i not in used_t]
    return pairs, fp, fn


def ratio(a: int, b: int) -> str:
    return "" if b == 0 else f"{a / b:.4f}"


def subject_ids() -> list[str]:
    path = RESEARCH / "subjects" / "classes.csv"
    if path.exists():
        with path.open(encoding="utf-8", newline="") as fh:
            return [r["id"] for r in csv.DictReader(fh) if r.get("id")]
    return sorted(p.stem for p in (RESEARCH / "labels").glob("*.json") if "_" not in p.stem)


def findings_path(sid: str, cond: str) -> Path | None:
    out = RESEARCH / "llm" / "outputs"
    for name in (f"{sid}_{cond}_mapped.json", f"{sid}_{cond}.json"):
        if (out / name).exists():
            return out / name
    return None


def cmd_score(args) -> int:
    rows, detail = [], []
    totals = {c: [0, 0, 0] for c in CONDITIONS}
    for sid in subject_ids():
        lab = RESEARCH / "labels" / f"{sid}.json"
        if not lab.exists():
            print(f"{sid}: chưa có labels/{sid}.json (nhãn cuối), bỏ qua", file=sys.stderr)
            continue
        truth = load_labels(lab)
        for cond in CONDITIONS:
            fp_path = findings_path(sid, cond)
            if fp_path is None:
                print(f"{sid} {cond}: chưa có output LLM, bỏ qua", file=sys.stderr)
                continue
            if cond == "C1" and not fp_path.name.endswith("_mapped.json"):
                print(f"{sid} C1: dùng {fp_path.name}; C1 cần file _mapped.json ánh xạ tay", file=sys.stderr)
            try:
                pred, skipped = load_findings(fp_path)
            except LlmOutputError as e:
                print(f"{sid} {cond}: output LLM không chấm được, bỏ qua ({e})", file=sys.stderr)
                detail.append([sid, cond, "INVALID_OUTPUT", "", "", "", "", str(e)[:200]])
                continue
            pairs, fp, fn = match(truth, pred, args.tolerance)
            tp = len(pairs)
            rows.append({"id": sid, "condition": cond, "tp": tp, "fp": len(fp), "fn": len(fn),
                         "precision": ratio(tp, tp + len(fp)), "recall": ratio(tp, tp + len(fn)),
                         "n_labels": len(truth), "n_findings": len(pred), "n_unmapped": len(skipped),
                         "source": fp_path.name})
            for c, v in zip(("tp", "fp", "fn"), (tp, len(fp), len(fn))):
                totals[cond][("tp", "fp", "fn").index(c)] += v
            for t, p in pairs:
                detail.append([sid, cond, "TP", t.group, t.line, p.line, t.raw, p.raw])
            for p in fp:
                detail.append([sid, cond, "FP", p.group, "", p.line, "", p.raw])
            for t in fn:
                detail.append([sid, cond, "FN", t.group, t.line, "", t.raw, ""])
            for s in skipped:
                detail.append([sid, cond, "UNMAPPED", "", "", s.get("line", ""), "", s.get("smell", "")])
    for cond, (tp, fp, fn) in totals.items():
        if any(r["condition"] == cond for r in rows):
            rows.append({"id": "ALL", "condition": cond, "tp": tp, "fp": fp, "fn": fn,
                         "precision": ratio(tp, tp + fp), "recall": ratio(tp, tp + fn),
                         "n_labels": "", "n_findings": "", "n_unmapped": "", "source": "micro-average"})
    res = RESEARCH / "results"
    res.mkdir(parents=True, exist_ok=True)
    fields = ["id", "condition", "tp", "fp", "fn", "precision", "recall",
              "n_labels", "n_findings", "n_unmapped", "source"]
    with (res / "smells.csv").open("w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=fields)
        w.writeheader()
        w.writerows(rows)
    with (res / "smells_detail.csv").open("w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["id", "condition", "outcome", "group", "label_line", "llm_line", "label_code", "llm_smell"])
        w.writerows(detail)
    print(f"Ghi {len(rows)} dòng vào research/results/smells.csv")
    return 0


def cmd_agreement(args) -> int:
    """Đồng thuận giữa 2 người gán: cặp khớp (cùng nhóm, ±3 dòng) / số smell khác nhau gộp lại."""
    a_name, b_name = args.annotators
    rows, tot_m, tot_u = [], 0, 0
    for sid in subject_ids():
        pa = RESEARCH / "labels" / f"{sid}_{a_name}.json"
        pb = RESEARCH / "labels" / f"{sid}_{b_name}.json"
        if not (pa.exists() and pb.exists()):
            print(f"{sid}: thiếu {pa.name} hoặc {pb.name}, bỏ qua", file=sys.stderr)
            continue
        la, lb = load_labels(pa), load_labels(pb)
        pairs, only_b, only_a = match(la, lb, args.tolerance)
        union = len(pairs) + len(only_a) + len(only_b)
        tot_m += len(pairs)
        tot_u += union
        rows.append({"id": sid, f"n_{a_name}": len(la), f"n_{b_name}": len(lb), "agreed": len(pairs),
                     f"only_{a_name}": len(only_a), f"only_{b_name}": len(only_b),
                     "agreement": ratio(len(pairs), union) if union else "1.0000"})
    rows.append({"id": "ALL", "agreed": tot_m, "agreement": ratio(tot_m, tot_u) if tot_u else ""})
    res = RESEARCH / "results"
    res.mkdir(parents=True, exist_ok=True)
    fields = ["id", f"n_{a_name}", f"n_{b_name}", "agreed", f"only_{a_name}", f"only_{b_name}", "agreement"]
    with (res / "label_agreement.csv").open("w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=fields)
        w.writeheader()
        w.writerows(rows)
    print(f"Đồng thuận chung: {tot_m}/{tot_u} -> research/results/label_agreement.csv")
    return 0


def main(argv=None) -> int:
    for stream in (sys.stdout, sys.stderr):  # console Windows mặc định cp1252, không in được tiếng Việt
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    ap =argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("score")
    s.add_argument("--tolerance", type=int, default=TOLERANCE)
    s.set_defaults(fn=cmd_score)
    a = sub.add_parser("agreement")
    a.add_argument("--annotators", nargs=2, default=["uyen", "vy"])
    a.add_argument("--tolerance", type=int, default=TOLERANCE)
    a.set_defaults(fn=cmd_agreement)
    args = ap.parse_args(argv)
    return args.fn(args)


if __name__ == "__main__":
    sys.exit(main())
