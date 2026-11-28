# 4. Results — bản nháp (Vy)

> **Trạng thái 28/11 19:30.** Đã có số: baseline PELA (4/5 lớp). Chưa có số: RQ1 (chờ nhãn cuối
> `labels/<id>.json` và output C1/C2 của Thịnh), RQ2 (chờ `behavior.csv` của Văn và đo lại sau refactor).
> Mọi số trong mục này lấy từ `research/results/metrics.csv`; bảng sinh bằng
> `python -I research/harness/make_tables.py` (xem `paper/tables.md`, `paper/tables.tex`).
> Chỗ `[TODO: ...]` là chưa có số — **không điền số ước lượng**.

## 4.1 Baseline của bộ test PELA

Trước khi refactor, chúng tôi đo line/branch coverage bằng JaCoCo và mutation score bằng PIT 1.30.2
(bộ mutator mặc định) trên **cùng một bộ test viết tay** của từng lớp (Bảng `tab:baseline`, Hình
`figures/baseline.svg`). Test strength là tỉ lệ mutant bị phát hiện trong số mutant được test phủ tới.

| ID | Lớp | Line | Branch | Mutation | Test strength | Killed/Total |
|---|---|---|---|---|---|---|
| P01 | LockoutPolicy | 92,9% | 77,3% | 94,4% | 94,4% | 17/18 |
| P02 | AccountStanding | 100% | 100% | 100% | 100% | 3/3 |
| P03 | DuplicatePromptService | — | — | — | — | — |
| P04 | PromptEmbeddingService | 93,6% | 85,7% | 92,9% | 92,9% | 13/14 |
| P05 | WritingGradingService | 96,4% | 100% | 94,5% | 100% | 52/55 |

Trên bốn lớp đo được, line coverage từ 92,9% đến 100% và mutation score từ 92,9% đến 100%; gộp lại
PIT sinh 90 mutant, test phát hiện 85 (94,4%). Branch coverage thấp nhất ở P01 (77,3%). Ở P05, 3 mutant
không được test nào phủ tới, nên mutation score (94,5%) thấp hơn test strength (100%). P02 chỉ có
3 mutant nên con số 100% không nói được nhiều. P03 chưa đo được: lớp này chỉ được kiểm thử qua một
test tích hợp dùng Testcontainers, test này tự bỏ qua khi không có Docker.

Các số này cho thấy bộ test PELA đã mạnh trước khi có LLM tham gia: khoảng trống để refactor làm tăng
coverage hay mutation score là nhỏ (ví dụ P01 còn 22,7 điểm % branch). Vì vậy với PELA, câu hỏi chính
của RQ2 là refactor có **giữ** được các độ đo này không, hơn là có tăng không.

## 4.2 RQ1 — LLM phát hiện testability smell

[TODO: Bảng `tab:rq1` — TP/FP/FN, precision, recall cho C1 và C2, từ `results/smells.csv`.]

[TODO: Độ đồng thuận giữa hai người gán, từ `results/label_agreement.csv`: "đồng thuận x%, y/z smell cần phân xử".]

[TODO: Nhận xét về false positive trên lớp PELA — mục 4 của RESEARCH_GUIDE coi PELA là case study đối chứng:
LLM báo smell trên code đã tốt thì tính FP.]

## 4.3 RQ2 — Giữ hành vi và độ đo sau refactor

[TODO: Bảng `tab:rq2` — biên dịch, pass test cũ (x/y), ΔLine, ΔBranch, ΔMutation cho C1 và C2.
Δ tính bằng điểm %, so với dòng `original` ở trên; hình `figures/delta_C1.svg`, `delta_C2.svg`.]

[TODO: Lưu ý khi diễn giải Δ: bộ test giữ nguyên, nên nếu refactor thêm code (constructor mới, interface
Clock…) thì mẫu số coverage/mutant đổi; báo cả killed/total, không chỉ tỉ lệ.]

## 4.4 Ví dụ trước/sau refactor

[TODO: Một lớp có smell thật (ưu tiên SF110), trích ≤ 10 dòng trước và sau, kèm smell và kết quả test.]

## Ghi chú cho người ráp bài (không đưa vào bài)

- Số "line 90%, mutation 75%, test strength 78%" trong RESEARCH_GUIDE mục 9 **không** khớp với bảng trên và
  không có file nào trong `results/` sinh ra nó. Cần hỏi nhóm đó là số của phạm vi nào (toàn backend? lần đo
  cũ?) trước khi dùng; nếu không lần lại được thì dùng bảng này.
- Bảng dùng line coverage của JaCoCo. Ở P01, PIT tự báo 13/15 dòng còn JaCoCo báo 13/14, vì hai công cụ đếm dòng khác nhau.
- Lần đo: LOG.md mục "2026-11-28 19:07", git sha 273d25f.
