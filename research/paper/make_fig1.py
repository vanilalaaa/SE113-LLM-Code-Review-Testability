"""Vẽ Fig. 1 (quy trình nghiên cứu) cho một cột IEEE, chỉ dùng thư viện chuẩn: python -I research/paper/make_fig1.py

Đầu ra: research/paper/fig1_pipeline.svg, 3,45 x 2,95 inch (1 đơn vị SVG = 1/100 inch), chữ 7–8 pt.
Bản PNG để chèn Word: xuất SVG này bằng trình duyệt ở 600 dpi; chèn đúng bề rộng cột, không phóng to.
"""

from pathlib import Path
from xml.sax.saxutils import escape

W, H = 345, 295
GREY, BLUE = "#f2f2f2", "#e6edf8"
LX, RX, BW = 3, 181, 161  # mép trái cột trái/phải và bề rộng hộp
PT = 100 / 72
out = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W / 100}in" height="{H / 100}in" viewBox="0 0 {W} {H}" '
       'font-family="\'Times New Roman\', Times, serif">',
       '<defs><marker id="a" viewBox="0 0 8 6" refX="8" refY="3" markerWidth="7" markerHeight="5.2" '
       'markerUnits="userSpaceOnUse" orient="auto"><path d="M0 0 L8 3 L0 6 Z"/></marker></defs>',
       f'<rect width="{W}" height="{H}" fill="white"/>']


def text(x, y, s, size, extra="", anchor="middle"):
    out.append(f'<text x="{x}" y="{y:.1f}" font-size="{size * PT:.2f}" text-anchor="{anchor}" {extra}>{escape(s)}</text>')


def box(x, y, w, h, title, lines, color=GREY):
    """(x, y) là góc trên trái."""
    out.append(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="4" fill="{color}" stroke="black" stroke-width="1"/>')
    step = 11.5
    first = y + h / 2 - step * len(lines) / 2 + 3.4
    text(x + w / 2, first, title, 8, 'font-weight="bold"')
    for i, line in enumerate(lines, 1):
        text(x + w / 2, first + i * step, line, 7)


def arrow(x1, y1, x2, y2):
    out.append(f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="black" stroke-width="1.1" marker-end="url(#a)"/>')


lc, rc = LX + BW / 2, RX + BW / 2
box(LX, 3, RX + BW - LX, 34, "Subject classes",
    ["3 original PELA classes and 3 seeded copies (12 inserted smells)"])
box(LX, 54, BW, 54, "(1) Ground truth",
    ["original: 2 annotators", "seeded: inserted, then reviewed", "rubric CTL / OBS / CPX"])
box(RX, 54, BW, 54, "(2) LLM review",
    ["Gemini, temperature 0, 3 runs", "C1 generic, C2 rubric,", "C3 refined rubric + line numbers"])
box(LX, 128, BW, 54, "(3) Smell matching",
    ["C1 changes mapped to groups", "same group, line ±3;", "CPX-1 by enclosing method"])
box(RX, 128, BW, 54, "(4) Behavior check",
    ["original classes only", "C1, C2: run 1; C3: runs 1–3", "compile + existing tests"])
box(RX, 199, BW, 42, "(5) JaCoCo + PIT", ["only if all tests pass", "same tests as the original"])
box(LX, 258, BW, 34, "RQ1: detection", ["precision, recall, stability"], BLUE)
box(RX, 258, BW, 34, "RQ2: behavior and measures", ["tests passed, Δcoverage, Δmutation"], BLUE)

arrow(lc, 37, lc, 54)
arrow(rc, 37, rc, 54)
arrow(lc, 108, lc, 128)
arrow(rc, 108, rc, 128)
arrow(RX, 100, LX + BW, 136)
arrow(rc, 182, rc, 199)
arrow(rc, 241, rc, 258)
arrow(lc, 182, lc, 258)
text(rc + 5, 120.5, "refactored code", 6.5, 'font-style="italic"', "start")
text(LX + BW - 3, 120.5, "findings", 6.5, 'font-style="italic"', "end")
out.append("</svg>")

if __name__ == "__main__":
    Path(__file__).with_name("fig1_pipeline.svg").write_text("\n".join(out) + "\n", encoding="utf-8", newline="\n")
