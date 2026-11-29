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

Khớp theo độ hạt (granularity-aware, mặc định của `score`):
  - Controllability / Observability: cấp dòng, như trên (cùng nhóm, lệch <= 3 dòng).
  - Complexity (CPX-1) là thuộc tính của cả method, và nhãn ghi ở dòng khai báo method (quy ước gán nhãn 1).
    Vì vậy line của finding Complexity được quy về dòng khai báo của method bao quanh nó (tìm trong mã nguồn
    gốc của lớp, đường dẫn lấy từ subjects/classes.csv), rồi mới khớp. Dữ liệu gốc (line) không bị sửa.
  - Gộp trùng: các finding Complexity cùng quy về một method chỉ tính là 1 dự đoán (khoá: lớp, dòng khai báo
    method, nhóm); các bản trùng ghi DUPLICATE vào detail, không tính FP.
  - `score --strict-lines`: tắt cả hai bước trên (khớp dòng thuần) để làm phép kiểm tra độ nhạy; ghi ra
    smells_strict.csv và smells_detail_strict.csv, không đè kết quả chính.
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


_TYPE_KEYWORDS = re.compile(r"\b(class|interface|enum|record)\b")


def _blank_comments_and_literals(src: str) -> str:
    """Thay chú thích, chuỗi, ký tự bằng khoảng trắng (giữ nguyên xuống dòng) để đếm ngoặc cho đúng."""
    out, i, n = [], 0, len(src)
    while i < n:
        c, nxt = src[i], src[i + 1] if i + 1 < n else ""
        if c == "/" and nxt == "/":
            j = src.find("\n", i)
            j = n if j < 0 else j
            out.append(" " * (j - i))
            i = j
        elif c == "/" and nxt == "*":
            j = src.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out.append(re.sub(r"[^\n]", " ", src[i:j]))
            i = j
        elif src.startswith('"""', i):
            j = src.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out.append(re.sub(r"[^\n]", " ", src[i:j]))
            i = j
        elif c in "\"'":
            j = i + 1
            while j < n and src[j] != c and src[j] != "\n":
                j += 2 if src[j] == "\\" else 1
            j = min(j + 1, n)
            out.append(" " * (j - i))
            i = j
        else:
            out.append(c)
            i += 1
    return "".join(out)


def method_ranges(src: str) -> list[tuple[int, int]]:
    """Phạm vi (dòng khai báo, dòng '}' đóng) của mọi method/constructor trong một file Java, đánh số từ 1.

    Bộ quét nhẹ, không phải parser đầy đủ: bỏ chú thích/chuỗi, theo dõi ngoặc nhọn; một '{' ở cấp thành viên
    của kiểu là thân method nếu phần đầu có '(' (method, constructor) hoặc là compact constructor của record.
    Dòng khai báo là dòng của token đầu tiên sau các annotation (khớp quy ước gán nhãn CPX-1).
    """
    text = _blank_comments_and_literals(src)
    line_of = [0] * (len(text) + 1)
    ln = 1
    for k, ch in enumerate(text):
        line_of[k] = ln
        if ch == "\n":
            ln += 1
    stack: list[tuple[str, int]] = []  # (loại, dòng khai báo) — loại: type / method / other
    header_start, ranges = 0, []
    for k, ch in enumerate(text):
        at_member = not stack or stack[-1][0] == "type"
        if ch == "{":
            kind, decl = "other", 0
            if at_member:
                header = text[header_start:k]
                if _TYPE_KEYWORDS.search(header):
                    kind = "type"
                elif "=" not in header.split("(")[0] and header.strip() not in ("", "static"):
                    kind = "method"
                    body = re.sub(r"@[\w.]+(\s*\([^()]*\))?", lambda m: re.sub(r"[^\n]", " ", m.group()), header)
                    first = len(body) - len(body.lstrip())
                    decl = line_of[header_start + first]
            stack.append((kind, decl))
            header_start = k + 1
        elif ch == "}":
            if stack:
                kind, decl = stack.pop()
                if kind == "method":
                    ranges.append((decl, line_of[k]))
            header_start = k + 1
        elif ch == ";" and at_member:
            header_start = k + 1
    return sorted(ranges)


def enclosing_method_line(ranges: list[tuple[int, int]], line: int) -> int | None:
    """Dòng khai báo của method trong cùng nhất chứa `line`; None nếu `line` không nằm trong method nào."""
    best = None
    for start, end in ranges:
        if start <= line <= end and (best is None or start >= best):
            best = start
    return best


def source_for(sid: str) -> str | None:
    path = RESEARCH / "subjects" / "classes.csv"
    if not path.exists():
        return None
    with path.open(encoding="utf-8", newline="") as fh:
        for r in csv.DictReader(fh):
            if r.get("id") == sid and r.get("file_path"):
                f = ROOT / r["file_path"]
                return f.read_text(encoding="utf-8") if f.exists() else None
    return None


def to_method_level(items: list[Item], ranges: list[tuple[int, int]]) -> tuple[list[Item], list[Item]]:
    """Quy finding Complexity về dòng khai báo method bao quanh, rồi gộp trùng theo (dòng method, nhóm).

    Trả (danh sách đã quy và gộp, các bản trùng bị gộp). Nhóm khác giữ nguyên.
    """
    kept, dups, seen = [], [], set()
    for it in items:
        if it.group == "Complexity" and it.line >= 0:
            m = enclosing_method_line(ranges, it.line)
            if m is not None:
                it = Item(it.group, m, it.raw, it.reason)
            key = (it.group, it.line)
            if key in seen:
                dups.append(it)
                continue
            seen.add(key)
        kept.append(it)
    return kept, dups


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
        ranges: list[tuple[int, int]] = []
        if not args.strict_lines:
            src = source_for(sid)
            if src is None:
                print(f"{sid}: không đọc được mã nguồn gốc, Complexity khớp theo dòng", file=sys.stderr)
            else:
                ranges = method_ranges(src)
            truth, _ = to_method_level(truth, ranges)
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
            dups: list[Item] = []
            if not args.strict_lines:
                pred, dups = to_method_level(pred, ranges)
            pairs, fp, fn = match(truth, pred, args.tolerance)
            tp = len(pairs)
            rows.append({"id": sid, "condition": cond, "tp": tp, "fp": len(fp), "fn": len(fn),
                         "precision": ratio(tp, tp + len(fp)), "recall": ratio(tp, tp + len(fn)),
                         "n_labels": len(truth), "n_findings": len(pred), "n_unmapped": len(skipped),
                         "source": fp_path.name, "n_merged": len(dups)})
            for p in dups:
                detail.append([sid, cond, "DUPLICATE", p.group, "", p.line, "", p.raw])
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
              "n_labels", "n_findings", "n_unmapped", "source", "n_merged"]
    suffix = "_strict" if args.strict_lines else ""
    with (res / f"smells{suffix}.csv").open("w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=fields)
        w.writeheader()
        w.writerows(rows)
    with (res / f"smells_detail{suffix}.csv").open("w", encoding="utf-8", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["id", "condition", "outcome", "group", "label_line", "llm_line", "label_code", "llm_smell"])
        w.writerows(detail)
    print(f"Ghi {len(rows)} dòng vào research/results/smells{suffix}.csv")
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
    s.add_argument("--strict-lines", action="store_true",
                   help="khớp dòng thuần cho mọi nhóm (kiểm tra độ nhạy); ghi smells_strict.csv")
    s.set_defaults(fn=cmd_score)
    a = sub.add_parser("agreement")
    a.add_argument("--annotators", nargs=2, default=["uyen", "vy"])
    a.add_argument("--tolerance", type=int, default=TOLERANCE)
    a.set_defaults(fn=cmd_agreement)
    args = ap.parse_args(argv)
    return args.fn(args)


if __name__ == "__main__":
    sys.exit(main())
