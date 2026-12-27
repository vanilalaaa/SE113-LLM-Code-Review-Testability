"""Chấm smell LLM báo so với nhãn thủ công (RESEARCH_GUIDE mục 5, bước 5) và đo đồng thuận nhãn (bước 1).

Chỉ dùng thư viện chuẩn. Chạy từ gốc repo:

    python -I research/harness/score_smells.py score       # -> research/results/smells.csv, smells_detail.csv,
                                                           #    smells_recall.csv, smells_stability.csv
    python -I research/harness/score_smells.py agreement   # -> research/results/label_agreement.csv

Quy tắc khớp (mục 5):
  - TP: cùng NHÓM smell (Controllability / Observability / Complexity) và lệch dòng <= 3.
  - FP: LLM báo mà nhãn không có. Finding có line = -1 (không có vị trí) luôn là FP.
  - FN: nhãn có mà LLM bỏ sót.
  Mỗi nhãn chỉ khớp tối đa 1 finding (khớp 1-1, ưu tiên cặp lệch dòng ít nhất).
  Nhãn có "is_smell": false là ghi chú, không tính vào ground truth.

Nguồn findings của LLM cho lớp <id>, điều kiện <C>, lần chạy <k> (trong research/llm/outputs/):
  <id>_<C>_run<k>.json; riêng lần 1 có thể là file không hậu tố <id>_<C>.json (C1, C2 đợt v1). Có cả hai thì
  dừng và báo lỗi, vì không biết file nào là lần 1.
  C1 là văn bản tự do nên chỉ chấm file ánh xạ tay <id>_<C>_run<k>_mapped.json (lần 1 cũ: <id>_C1_mapped.json).
  C1 chưa có file ánh xạ, hoặc còn mục để trống "smell", thì ghi PENDING_MAPPING vào detail và không chấm
  (không tính là bỏ sót).
  Cả hai dạng: {"findings": [{"smell": ..., "line": ..., "reason": ...}, ...]}, hoặc file bọc của
  research/llm/run_llm_review.py ({"status": "OK", "parsed": {"findings": [...]}, ...}). File bọc có status
  khác OK (API_ERROR, INVALID_OUTPUT, DRY_RUN) thì bỏ qua lớp đó và ghi INVALID_OUTPUT vào detail.
  Nhóm lấy từ "smell", thiếu thì từ "code" (CTL-x/OBS-x/CPX-x).
  Finding mà "smell" không quy về được nhóm nào (C1: thay đổi ngoài rubric, "none"/"OTHER") không tính là FP;
  số lượng báo ở cột n_unmapped (cả dòng từng lớp lẫn dòng ALL).

Lớp cấy smell (nhãn có "annotator": "seeded"): mỗi nhãn là smell cấy hoặc smell tự nhiên có sẵn từ bản gốc, đọc
từ trường "origin" (seeded/natural) nếu có, không thì từ đầu "reason" ("cấy:" / "tự nhiên").

Kết quả của `score`:
  - smells.csv: mỗi dòng là một (lớp, điều kiện, lần chạy); dòng ALL gộp theo (dataset, điều kiện, lần chạy),
    lớp cũ (original) và lớp cấy (seeded) không trộn. n_classes < số lớp đã gán nhãn nghĩa là còn thiếu output.
  - smells_recall.csv: recall theo dataset, nguồn gốc nhãn và nhóm smell. Recall của các smell cấy là các dòng
    origin=seeded, group=ALL. run=ALL gộp mọi lần chạy. Cột tp_code, recall_code là phép kiểm tra độ nhạy: đếm nhãn
    có đúng mã smell trong câu trả lời, bỏ qua số dòng (cho biết LLM nhận ra smell nhưng ghi sai vị trí). Để trống
    với C1 vì ánh xạ tay chỉ tới cấp nhóm. Không dùng thay recall chính.
  - smells_stability.csv: độ ổn định giữa các lần chạy. Hai lần được so bằng đúng quy tắc khớp ở trên;
    jaccard = số cặp khớp / số finding khác nhau gộp lại, lấy trung bình mọi cặp lần chạy (hai lần cùng không
    báo gì = 1). Mục ngoài rubric (n_unmapped) không tham gia.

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
from collections import Counter
from dataclasses import dataclass, replace
from itertools import combinations
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESEARCH = ROOT / "research"
TOLERANCE = 3
GROUPS = ("Controllability", "Observability", "Complexity")
CONDITIONS = ("C1", "C2", "C3")
ORIGINS = ("seeded", "natural")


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
    origin: str = "natural"  # chỉ có nghĩa với nhãn: "seeded" (smell cấy) hoặc "natural"
    code: str = ""  # mã LLM báo (CTL-2, …), chỉ dùng cho recall_code


def label_origin(path: Path, smell: dict) -> str:
    """Nguồn gốc một nhãn trong file nhãn của lớp cấy. Không xác định được thì báo lỗi, không đoán."""
    origin = smell.get("origin")
    if origin is None:
        reason = smell.get("reason", "").strip().lower()
        origin = "seeded" if reason.startswith("cấy") else "natural" if reason.startswith("tự nhiên") else None
    if origin not in ORIGINS:
        raise ValueError(f"{path}: dòng {smell.get('line')}: không rõ smell cấy hay tự nhiên "
                         '(cần "origin", hoặc "reason" bắt đầu bằng "cấy:" / "tự nhiên")')
    return origin


def is_seeded_file(path: Path) -> bool:
    return json.loads(path.read_text(encoding="utf-8")).get("annotator") == "seeded"


def load_labels(path: Path) -> list[Item]:
    data = json.loads(path.read_text(encoding="utf-8"))
    seeded = data.get("annotator") == "seeded"
    out = []
    for s in data.get("smells", []):
        if s.get("is_smell", True) is False:
            continue
        g = to_group(s.get("code"))
        if g is None:
            raise ValueError(f"{path}: mã smell không hợp lệ: {s.get('code')!r}")
        out.append(Item(g, int(s["line"]), s["code"], s.get("reason", ""),
                        label_origin(path, s) if seeded else "natural"))
    return out


class LlmOutputError(Exception):
    """File output LLM không chấm được (gọi API lỗi, JSON sai schema, mới chạy khô)."""


class PendingMappingError(Exception):
    """C1 chưa ánh xạ tay xong nên chưa chấm được."""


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
        kept.append(Item(g, -1 if line is None else int(line), f.get("smell", ""), f.get("reason", ""),
                         code=(f.get("code") or "").strip().upper()))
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
                it = replace(it, line=m)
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


def run_numbers(sid: str, cond: str) -> list[int]:
    """Các lần chạy đã có file (output gốc hoặc ánh xạ) của một lớp và điều kiện."""
    pat = re.compile(rf"{re.escape(sid)}_{re.escape(cond)}(?:_run(\d+))?(?:_mapped)?\.json")
    found = (pat.fullmatch(p.name) for p in (RESEARCH / "llm" / "outputs").glob("*.json"))
    return sorted({int(m.group(1) or 1) for m in found if m})


def findings_path(sid: str, cond: str, run: int = 1) -> Path | None:
    """File để chấm; ưu tiên bản ánh xạ tay. Lần 1 nhận cả tên không hậu tố của đợt v1."""
    out = RESEARCH / "llm" / "outputs"
    stems = [f"{sid}_{cond}_run{run}"] + ([f"{sid}_{cond}"] if run == 1 else [])
    for suffix in ("_mapped.json", ".json"):
        hits = [out / (stem + suffix) for stem in stems if (out / (stem + suffix)).exists()]
        if len(hits) > 1:
            raise SystemExit(f"{sid} {cond}: có cả {hits[0].name} và {hits[1].name}, không rõ file nào là lần chạy 1")
        if hits:
            return hits[0]
    return None


def load_run(path: Path, cond: str) -> tuple[list[Item], list[dict]]:
    """Đọc findings của một lần chạy; C1 chỉ nhận file đã ánh xạ tay đầy đủ."""
    if cond == "C1":
        data = json.loads(path.read_text(encoding="utf-8"))
        if not path.name.endswith("_mapped.json"):
            if data.get("status", "OK") != "OK":
                raise LlmOutputError(f"{path.name}: status={data['status']}, errors={data.get('errors', [])}")
            raise PendingMappingError(f"{path.name}: chưa có file _mapped.json")
        blank = sum(1 for f in data.get("findings", []) if not (f.get("smell") or f.get("code")))
        if blank:
            raise PendingMappingError(f"{path.name}: còn {blank} mục để trống smell")
    return load_findings(path)


def stability_row(sid: str, cond: str, dataset: str, preds: dict[int, list[Item]], tol: int) -> dict:
    scores = []
    for a, b in combinations(preds.values(), 2):
        pairs, only_b, only_a = match(a, b, tol)
        union = len(pairs) + len(only_a) + len(only_b)
        scores.append(len(pairs) / union if union else 1.0)
    return {"id": sid, "dataset": dataset, "condition": cond, "n_runs": len(preds),
            "runs": " ".join(map(str, preds)), "n_findings": " ".join(str(len(p)) for p in preds.values()),
            "identical": "" if not scores else "yes" if min(scores) == 1 else "no",
            "jaccard": "" if not scores else f"{sum(scores) / len(scores):.4f}"}


def code_hits(truth: list[Item], pred: list[Item]) -> dict[Item, bool]:
    """Mỗi nhãn: câu trả lời có nêu đúng mã đó không (bỏ qua dòng; mỗi finding dùng cho tối đa 1 nhãn)."""
    left, out = Counter(p.code for p in pred), {}
    for t in truth:
        out[t] = left[t.raw] > 0
        left[t.raw] -= out[t]
    return out


def recall_rows(hits: list[tuple]) -> list[dict]:
    """hits: (dataset, origin, group, condition, run, đã phát hiện?, đúng mã? hoặc None) cho mỗi nhãn ở mỗi lần chạy đã chấm."""
    acc: dict[tuple, list[int]] = {}
    for dataset, origin, group, cond, run, found, by_code in hits:
        for g in (group, "ALL"):
            for r in (run, "ALL"):
                a = acc.setdefault((dataset, origin, g, cond, r), [0, 0, 0])
                a[0 if found else 1] += 1
                a[2] += bool(by_code)

    def order(key):
        dataset, origin, group, cond, run = key
        return (dataset, ORIGINS.index(origin), cond, (*GROUPS, "ALL").index(group), run == "ALL", str(run).zfill(4))

    return [{"dataset": k[0], "origin": k[1], "group": k[2], "condition": k[3], "run": k[4],
             "tp": tp, "fn": fn, "n_labels": tp + fn, "recall": ratio(tp, tp + fn),
             "tp_code": "" if k[3] == "C1" else by_code,
             "recall_code": "" if k[3] == "C1" else ratio(by_code, tp + fn)}
            for k, (tp, fn, by_code) in sorted(acc.items(), key=lambda kv: order(kv[0]))]


SUM_FIELDS = ("tp", "fp", "fn", "n_labels", "n_findings", "n_unmapped", "n_merged")


def write_csv(path: Path, fields: list[str], rows: list[dict]) -> None:
    with path.open("w", encoding="utf-8", newline="") as fh:
        w = csv.DictWriter(fh, fieldnames=fields)
        w.writeheader()
        w.writerows(rows)


def cmd_score(args) -> int:
    rows, detail, stability, hits = [], [], [], []
    for sid in subject_ids():
        lab = RESEARCH / "labels" / f"{sid}.json"
        if not lab.exists():
            print(f"{sid}: chưa có labels/{sid}.json (nhãn cuối), bỏ qua", file=sys.stderr)
            continue
        dataset = "seeded" if is_seeded_file(lab) else "original"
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
            runs = run_numbers(sid, cond)
            if not runs:
                print(f"{sid} {cond}: chưa có output LLM, bỏ qua", file=sys.stderr)
            preds: dict[int, list[Item]] = {}
            for run in runs:
                def log(outcome, group="", label_line="", llm_line="", code="", smell="", origin=""):
                    detail.append({"id": sid, "condition": cond, "outcome": outcome, "group": group,
                                   "label_line": label_line, "llm_line": llm_line, "label_code": code,
                                   "llm_smell": smell, "run": run, "origin": origin})

                path = findings_path(sid, cond, run)
                try:
                    pred, skipped = load_run(path, cond)
                except (LlmOutputError, PendingMappingError) as e:
                    print(f"{sid} {cond} lần {run}: chưa chấm được, bỏ qua ({e})", file=sys.stderr)
                    log("PENDING_MAPPING" if isinstance(e, PendingMappingError) else "INVALID_OUTPUT",
                        smell=str(e)[:200])
                    continue
                by_code = code_hits(truth, pred) if cond != "C1" else {}
                dups: list[Item] = []
                if not args.strict_lines:
                    pred, dups = to_method_level(pred, ranges)
                preds[run] = pred
                pairs, fp, fn = match(truth, pred, args.tolerance)
                tp = len(pairs)
                rows.append({"id": sid, "condition": cond, "tp": tp, "fp": len(fp), "fn": len(fn),
                             "precision": ratio(tp, tp + len(fp)), "recall": ratio(tp, tp + len(fn)),
                             "n_labels": len(truth), "n_findings": len(pred), "n_unmapped": len(skipped),
                             "source": path.name, "n_merged": len(dups), "run": run, "dataset": dataset,
                             "n_classes": 1})
                for p in dups:
                    log("DUPLICATE", p.group, llm_line=p.line, smell=p.raw)
                for t, p in pairs:
                    log("TP", t.group, t.line, p.line, t.raw, p.raw, t.origin)
                    hits.append((dataset, t.origin, t.group, cond, run, True, by_code.get(t)))
                for p in fp:
                    log("FP", p.group, llm_line=p.line, smell=p.raw)
                for t in fn:
                    log("FN", t.group, t.line, code=t.raw, origin=t.origin)
                    hits.append((dataset, t.origin, t.group, cond, run, False, by_code.get(t)))
                for f in skipped:
                    log("UNMAPPED", llm_line=f.get("line", ""), smell=f.get("smell", ""))
            if preds:
                stability.append(stability_row(sid, cond, dataset, preds, args.tolerance))
    for dataset, cond, run in sorted({(r["dataset"], r["condition"], r["run"]) for r in rows}):
        part = [r for r in rows if (r["dataset"], r["condition"], r["run"]) == (dataset, cond, run)]
        s = {k: sum(r[k] for r in part) for k in SUM_FIELDS}
        rows.append({"id": "ALL", "condition": cond, **s, "precision": ratio(s["tp"], s["tp"] + s["fp"]),
                     "recall": ratio(s["tp"], s["tp"] + s["fn"]), "source": "micro-average",
                     "run": run, "dataset": dataset, "n_classes": len(part)})
    res = RESEARCH / "results"
    res.mkdir(parents=True, exist_ok=True)
    suffix = "_strict" if args.strict_lines else ""
    write_csv(res / f"smells{suffix}.csv",
              ["id", "condition", "tp", "fp", "fn", "precision", "recall", "n_labels", "n_findings", "n_unmapped",
               "source", "n_merged", "run", "dataset", "n_classes"], rows)
    write_csv(res / f"smells_detail{suffix}.csv",
              ["id", "condition", "outcome", "group", "label_line", "llm_line", "label_code", "llm_smell", "run",
               "origin"], detail)
    write_csv(res / f"smells_recall{suffix}.csv",
              ["dataset", "origin", "group", "condition", "run", "tp", "fn", "n_labels", "recall", "tp_code",
               "recall_code"], recall_rows(hits))
    write_csv(res / f"smells_stability{suffix}.csv",
              ["id", "dataset", "condition", "n_runs", "runs", "n_findings", "identical", "jaccard"], stability)
    print(f"Ghi {len(rows)} dòng vào research/results/smells{suffix}.csv (kèm _detail, _recall, _stability)")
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
