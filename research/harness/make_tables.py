"""Sinh bảng và hình cho mục 4 (Results) từ research/results/*.csv. Chỉ dùng thư viện chuẩn.

    python -I research/harness/make_tables.py

Đầu vào (file nào chưa có thì bảng đó ghi "chưa có dữ liệu", không bịa số):
  results/metrics.csv   id,condition,line_cov,branch_cov,mutation_score,test_strength,killed,total,...
  results/smells.csv    do score_smells.py sinh
  results/behavior.csv  id,condition,compiles,tests_passed,tests_total,error   (Văn, bước 3)
Đầu ra:
  paper/tables.md                 bảng Markdown để dán/duyệt nhanh
  paper/tables.tex                bảng LaTeX (booktabs) cho bản IEEE
  paper/figures/baseline.svg      biểu đồ cột baseline PELA (line, branch, mutation)
  paper/figures/delta_<C>.svg     Δ so với original, khi đã có dòng C1/C2 trong metrics.csv
  paper/figures/delta_mutation.svg  Δmutation của C1, C2, C3; C3 là trung bình các lần chạy đo được (C3_run<k>)
Mọi ô số đều lấy thẳng từ CSV; "—" là thiếu số đo (xem cột reason trong CSV).
"""

from __future__ import annotations

import csv
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "research" / "results"
PAPER = ROOT / "research" / "paper"

CLASS_NAMES = {}  # id -> tên lớp ngắn, lấy từ subjects/classes.csv nếu có
DASH = "—"


def read_csv(name: str) -> list[dict]:
    p = RESULTS / name
    if not p.exists():
        return []
    with p.open(encoding="utf-8", newline="") as fh:
        return list(csv.DictReader(fh))


def load_class_names() -> None:
    p = ROOT / "research" / "subjects" / "classes.csv"
    if p.exists():
        with p.open(encoding="utf-8", newline="") as fh:
            rows = csv.DictReader(fh)
            # classes.csv của harness Gradle-PIT (PR #8) có cột `fqn` và id 1–5, không phải
            # danh sách subject của harness này: chỉ đọc khi có cột `class_fqn`.
            if "class_fqn" in (rows.fieldnames or []):
                for r in rows:
                    CLASS_NAMES[r["id"]] = r["class_fqn"].rsplit(".", 1)[-1]
    # Lớp PELA baseline (đã đo) — dùng khi classes.csv chưa có.
    for k, v in {"P01": "LockoutPolicy", "P02": "AccountStanding", "P03": "DuplicatePromptService",
                 "P04": "PromptEmbeddingService", "P05": "WritingGradingService"}.items():
        CLASS_NAMES.setdefault(k, v)


def pct(v: str, digits: int = 1) -> str:
    if v in ("", None):
        return DASH
    return f"{float(v) * 100:.{digits}f}%"


def delta(after: str, before: str) -> str:
    if after in ("", None) or before in ("", None):
        return DASH
    d = (float(after) - float(before)) * 100
    return f"{d:+.1f} pp"


def md_table(header: list[str], rows: list[list[str]]) -> str:
    out = ["| " + " | ".join(header) + " |", "|" + "|".join("---" for _ in header) + "|"]
    out += ["| " + " | ".join(r) + " |" for r in rows]
    return "\n".join(out)


def tex_escape(s: str) -> str:
    return s.replace("%", r"\%").replace("_", r"\_").replace("&", r"\&").replace("—", "--")


def tex_table(caption: str, label: str, header: list[str], rows: list[list[str]]) -> str:
    cols = "l" + "r" * (len(header) - 1)
    lines = [r"\begin{table}[t]", r"\centering", rf"\caption{{{caption}}}", rf"\label{{{label}}}",
             r"\footnotesize", rf"\begin{{tabular}}{{{cols}}}", r"\toprule",
             " & ".join(tex_escape(h) for h in header) + r" \\", r"\midrule"]
    lines += [" & ".join(tex_escape(c) for c in r) + r" \\" for r in rows]
    lines += [r"\bottomrule", r"\end{tabular}", r"\end{table}"]
    return "\n".join(lines)


def baseline_table(metrics: list[dict]):
    header = ["ID", "Lớp", "Line", "Branch", "Mutation", "Test strength", "Killed/Total"]
    rows = []
    for r in sorted((m for m in metrics if m["condition"] == "original"), key=lambda m: m["id"]):
        kt = f"{r['killed']}/{r['total']}" if r["total"] else DASH
        rows.append([r["id"], CLASS_NAMES.get(r["id"], r["id"]), pct(r["line_cov"]), pct(r["branch_cov"]),
                     pct(r["mutation_score"]), pct(r["test_strength"]), kt])
    return header, rows


def rq1_table(smells: list[dict]):
    header = ["Lớp", "Điều kiện", "Lần", "TP", "FP", "FN", "Precision", "Recall", "OTHER"]
    rows = []
    for r in smells:
        name = f"Tổng {r['dataset']} (micro, {r['n_classes']} lớp)" if r["id"] == "ALL" else f"{r['id']} {CLASS_NAMES.get(r['id'], '')}".strip()
        rows.append([name, r["condition"], r["run"], r["tp"], r["fp"], r["fn"], pct(r["precision"]),
                     pct(r["recall"]), r["n_unmapped"]])
    return header, rows


def seeded_recall_table(recall: list[dict]):
    """Recall trên lớp cấy: smell cấy theo nhóm, và smell tự nhiên (CPX-1) để riêng."""
    header = ["Điều kiện", "Lần", "Cấy: Controllability", "Cấy: Observability", "Cấy: tổng", "Tự nhiên: CPX-1",
              "Cấy: đúng mã, bỏ qua dòng"]
    cols = [("seeded", "Controllability"), ("seeded", "Observability"), ("seeded", "ALL"), ("natural", "Complexity")]
    cell = {(r["condition"], r["run"], r["origin"], r["group"]): f"{r['tp']}/{r['n_labels']} ({pct(r['recall'])})"
            for r in recall if r["dataset"] == "seeded"}
    by_code = {(r["condition"], r["run"]): f"{r['tp_code']}/{r['n_labels']} ({pct(r['recall_code'])})" for r in recall
               if (r["dataset"], r["origin"], r["group"]) == ("seeded", "seeded", "ALL") and r["tp_code"]}
    keys = sorted({k[:2] for k in cell}, key=lambda k: (k[0], k[1] == "ALL", k[1]))
    return header, [[c, "gộp" if run == "ALL" else run, *(cell.get((c, run, *col), DASH) for col in cols),
                     by_code.get((c, run), DASH)]
                    for c, run in keys]


def stability_table(stability: list[dict]):
    header = ["Lớp", "Điều kiện", "Số lần chấm được", "Finding mỗi lần", "Giống hệt", "Jaccard TB"]
    return header, [[r["id"], r["condition"], r["n_runs"],
                     r["n_findings"].replace(" ", " / "), r["identical"], f"{float(r['jaccard']):.2f}"]
                    for r in stability if r["jaccard"]]


def rq2_table(metrics: list[dict], behavior: list[dict]):
    header = ["Lớp", "Điều kiện", "Biên dịch", "Pass test cũ", "ΔLine", "ΔBranch", "ΔMutation", "Killed/Total"]
    base = {m["id"]: m for m in metrics if m["condition"] == "original"}
    met = {(m["id"], m["condition"]): m for m in metrics}
    beh = {(b["id"], b["condition"]): b for b in behavior}
    keys = sorted({k for k in list(met) + list(beh) if k[1] != "original"})
    rows = []
    for sid, cond in keys:
        b, m, o = beh.get((sid, cond), {}), met.get((sid, cond), {}), base.get(sid, {})
        passed = f"{b['tests_passed']}/{b['tests_total']}" if b.get("tests_total") else DASH
        rows.append([f"{sid} {CLASS_NAMES.get(sid, '')}".strip(), cond, b.get("compiles", DASH) or DASH, passed,
                     delta(m.get("line_cov"), o.get("line_cov")), delta(m.get("branch_cov"), o.get("branch_cov")),
                     delta(m.get("mutation_score"), o.get("mutation_score")),
                     f"{m['killed']}/{m['total']}" if m.get("total") else DASH])
    return header, rows


PALETTE = ["#4269d0", "#efb118", "#3ca951"]  # 3 series, đủ tương phản trên nền trắng và in đen trắng (kèm nhãn số)


def bar_svg(title: str, groups: list[str], series: list[tuple[str, list[float | None]]],
            y_min: float = 0.0, y_max: float = 100.0, unit: str = "%",
            digits: int = 0) -> str:
    """Biểu đồ cột nhóm, SVG thuần. Giá trị None vẽ thành nhãn "n/a" (không vẽ cột 0)."""
    w, h, ml, mr, mt, mb = 640, 300, 48, 12, 36, 64
    pw, ph = w - ml - mr, h - mt - mb
    gw = pw / max(1, len(groups))
    bw = gw * 0.8 / len(series)

    def y(v: float) -> float:
        return mt + ph * (1 - (v - y_min) / (y_max - y_min))

    out = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" font-family="Helvetica, Arial, sans-serif" font-size="11">',
           f'<text x="{ml}" y="18" font-size="13" font-weight="bold">{title}</text>']
    step = (y_max - y_min) / 5
    for i in range(6):
        v = y_min + i * step
        out.append(f'<line x1="{ml}" x2="{w - mr}" y1="{y(v):.1f}" y2="{y(v):.1f}" stroke="#e5e5e5"/>')
        out.append(f'<text x="{ml - 6}" y="{y(v) + 4:.1f}" text-anchor="end" fill="#555">{v:g}{unit}</text>')
    if y_min < 0 < y_max:
        out.append(f'<line x1="{ml}" x2="{w - mr}" y1="{y(0):.1f}" y2="{y(0):.1f}" stroke="#333"/>')
    for gi, g in enumerate(groups):
        gx = ml + gi * gw + gw * 0.1
        for si, (_, vals) in enumerate(series):
            v = vals[gi]
            x = gx + si * bw
            if v is None:
                out.append(f'<text x="{x + bw / 2:.1f}" y="{y(max(y_min, 0)) - 4:.1f}" text-anchor="middle" fill="#888">n/a</text>')
                continue
            top, bottom = (y(v), y(max(y_min, 0))) if v >= 0 else (y(0), y(v))
            out.append(f'<rect x="{x:.1f}" y="{top:.1f}" width="{bw - 2:.1f}" height="{max(0.5, bottom - top):.1f}" fill="{PALETTE[si]}"/>')
            ty = top - 3 if v >= 0 else bottom + 11
            out.append(f'<text x="{x + bw / 2 - 1:.1f}" y="{ty:.1f}" text-anchor="middle" font-size="9">{v:.{digits}f}</text>')
        out.append(f'<text x="{ml + gi * gw + gw / 2:.1f}" y="{h - mb + 16}" text-anchor="middle">{g}</text>')
    lx = ml
    for si, (name, _) in enumerate(series):
        out.append(f'<rect x="{lx}" y="{h - 22}" width="10" height="10" fill="{PALETTE[si]}"/>')
        out.append(f'<text x="{lx + 14}" y="{h - 13}">{name}</text>')
        lx += 14 + 8 * len(name) + 18
    out.append("</svg>")
    return "\n".join(out)


def mutation_deltas(metrics: list[dict], sid: str, cond: str) -> list[float]:
    """Δmutation (điểm %) của mọi lần chạy đã đo của một điều kiện: "C3" gồm cả C3_run1, C3_run2, …"""
    base = next((m["mutation_score"] for m in metrics if (m["id"], m["condition"]) == (sid, "original")), "")
    return [(float(m["mutation_score"]) - float(base)) * 100 for m in metrics
            if base and m["mutation_score"] and m["id"] == sid and m["condition"].split("_run")[0] == cond]


def delta_mutation_figure(metrics: list[dict]) -> None:
    ids = sorted({m["id"] for m in metrics if m["condition"] != "original"})
    series = []
    for cond in ("C1", "C2", "C3"):
        runs = [mutation_deltas(metrics, i, cond) for i in ids]
        if any(runs):
            series.append((cond, [sum(r) / len(r) if r else None for r in runs]))
    if not series:
        return
    lim = max([5.0] + [abs(v) for _, vals in series for v in vals if v is not None])
    (PAPER / "figures" / "delta_mutation.svg").write_text(
        bar_svg("Δ mutation score so với original (điểm %; C3: trung bình các lần chạy)", ids, series,
                y_min=-lim, y_max=lim, unit="", digits=1), encoding="utf-8")


def num(v: str) -> float | None:
    return None if v in ("", None) else float(v) * 100


def main() -> int:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
    load_class_names()
    metrics, smells, behavior = read_csv("metrics.csv"), read_csv("smells.csv"), read_csv("behavior.csv")
    (PAPER / "figures").mkdir(parents=True, exist_ok=True)

    md, tex = ["# Bảng kết quả (sinh tự động từ research/results — không sửa tay)\n"], []
    sections = [
        ("Baseline PELA (condition = original)", "tab:baseline", baseline_table(metrics), "metrics.csv"),
        ("RQ1 — Phát hiện smell, C1, C2, C3 theo từng lần chạy", "tab:rq1", rq1_table(smells), "smells.csv"),
        ("RQ1 — Recall trên lớp cấy smell", "tab:seeded", seeded_recall_table(read_csv("smells_recall.csv")),
         "smells_recall.csv"),
        ("RQ1 — Độ ổn định giữa các lần chạy", "tab:stability", stability_table(read_csv("smells_stability.csv")),
         "smells_stability.csv"),
        ("RQ2 — Giữ hành vi và thay đổi độ đo sau refactor", "tab:rq2", rq2_table(metrics, behavior),
         "behavior.csv + metrics.csv"),
    ]
    for caption, label, (header, rows), src in sections:
        md.append(f"## {caption}\n\nNguồn: `research/results/{src}`\n")
        if rows:
            md.append(md_table(header, rows) + "\n")
            tex.append(tex_table(caption, label, header, rows) + "\n")
        else:
            md.append("_Chưa có dữ liệu._\n")
    (PAPER / "tables.md").write_text("\n".join(md), encoding="utf-8")
    (PAPER / "tables.tex").write_text("% Sinh bởi research/harness/make_tables.py — không sửa tay\n" + "\n".join(tex),
                                      encoding="utf-8")

    base = sorted((m for m in metrics if m["condition"] == "original"), key=lambda m: m["id"])
    if base:
        groups = [m["id"] for m in base]
        svg = bar_svg("Baseline PELA: coverage và mutation score (%)", groups, [
            ("Line (JaCoCo)", [num(m["line_cov"]) for m in base]),
            ("Branch (JaCoCo)", [num(m["branch_cov"]) for m in base]),
            ("Mutation (PIT)", [num(m["mutation_score"]) for m in base]),
        ])
        (PAPER / "figures" / "baseline.svg").write_text(svg, encoding="utf-8")
    by = {(m["id"], m["condition"]): m for m in metrics}
    for cond in ("C1", "C2"):
        ids = sorted(i for (i, c) in by if c == cond and (i, "original") in by)
        if not ids:
            continue
        def d(i, k):
            a, b = by[(i, cond)][k], by[(i, "original")][k]
            return None if "" in (a, b) else (float(a) - float(b)) * 100
        vals = [d(i, k) for i in ids for k in ("line_cov", "branch_cov", "mutation_score") if d(i, k) is not None]
        lim = max([5.0] + [abs(v) for v in vals])
        svg = bar_svg(f"{cond} so với original: Δ (điểm %)", ids, [
            ("ΔLine", [d(i, "line_cov") for i in ids]),
            ("ΔBranch", [d(i, "branch_cov") for i in ids]),
            ("ΔMutation", [d(i, "mutation_score") for i in ids]),
        ], y_min=-lim, y_max=lim, unit="")
        (PAPER / "figures" / f"delta_{cond}.svg").write_text(svg, encoding="utf-8")
    delta_mutation_figure(metrics)
    print(f"Ghi research/paper/tables.md, tables.tex, figures/ (metrics={len(metrics)}, "
          f"smells={len(smells)}, behavior={len(behavior)} dòng)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
