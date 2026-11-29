# Truy xuất nguồn số liệu Mục V & VI (`uyen_numbers_sources.md`)

Mọi con số trong [uyen_sec5_6_filled.md](uyen_sec5_6_filled.md) đều được lấy trực tiếp từ `research/results/`, `research/labels/`, `research/llm/outputs/` và `research/LOG.md`.

## 1. Bảng đối chiếu từng con số → File nguồn → Cách tính

| Con số trong bài (Mục V–VI) | File nguồn | Dòng / Trường dữ liệu & Công thức tính |
| --- | --- | --- |
| `3` subject classes (`P01`, `P04`, `P05`) out of `5` PELA candidates (`P02`, `P03` deferred) | `research/subjects/classes.csv` | 3 dòng có `note` chứa `run=v1` (`P01`, `P04`, `P05`); 2 dòng `run=deferred` (`P02`, `P03`). |
| `3` ground-truth smells (`0` in `P01`, `1` in `P04`, `2` in `P05`), all `CPX-1` (`P04` line `60`: `43` lines; `P05` line `163` và line `187`: `45` lines) | `research/labels/P01.json`, `P04.json`, `P05.json` | Đếm phần tử trong `smells` (không có `is_smell: false`): `0 + 1 + 2 = 3`. Độ dài method `backfill` (`60..102` = `43` dòng) và `saveResult` (`187..231` = `45` dòng). |
| `C2`: `0` findings, Precision undefined (`0/0`), Recall `0.0%` (`0/3`), `0` FP | `research/results/smells.csv` (dòng `ALL,C2`) & `P0{1,4,5}_C2.json` | `tp = 0, fp = 0, fn = 3`. `Precision = 0 / (0 + 0)` (không xác định / rỗng trong CSV), `Recall = 0 / (0 + 3) = 0.0000 (0.0%)`. |
| `C1` (method-level Complexity matching): Precision `33.3%` (`3/9`), Recall `100.0%` (`3/3`), `6` FP (`1` ở `P01`, `2` ở `P04`, `3` ở `P05`) | `research/results/smells.csv` (các dòng `P01,C1`, `P04,C1`, `P05,C1`, `ALL,C1`) | `P01`: `tp=0, fp=1, fn=0` (`0.0%`); `P04`: `tp=1, fp=2, fn=0` (`33.3%`, `n_merged=1`); `P05`: `tp=2, fp=3, fn=0` (`40.0%`). Tổng micro: `tp=3, fp=6, fn=0` → `Precision = 3/(3+6) = 3/9 = 0.3333 (33.3%)`, `Recall = 3/(3+0) = 1.0000 (100.0%)`. |
| `15` of `25` C1 edits outside the testability rubric | `research/results/smells.csv` (`n_unmapped`) & `P0{1,4,5}_C1_mapped.json` | Tổng mục thay đổi C1 = `6 (P01) + 7 (P04) + 12 (P05) = 25`. Tổng `n_unmapped` (`smell = "none"`): `5 + 3 + 7 = 15`. |
| `C1` (strict `±3`-line matching): Precision `10.0%` (`1/10`), Recall `33.3%` (`1/3`) | `research/results/smells_strict.csv` (dòng `ALL,C1`) | Không quy về dòng khai báo method và không gộp trùng: `tp = 1, fp = 9, fn = 2` → `Precision = 1/10 = 0.1000 (10.0%)`, `Recall = 1/3 = 0.3333 (33.3%)`. |
| Compilation rate: `3/3` (`C1`) và `3/3` (`C2`) | `research/results/behavior.csv` | Cột `compiles = yes` cho cả 6 dòng (`P01/P04/P05 × C1/C2`). |
| Pass all existing tests: `2/3` (`C1`) và `3/3` (`C2`); `P01_C1`: `11/17` passed (`6` failed: `UT-AUTH-34..39`) | `research/results/behavior.csv` & `research/LOG.md` | `C2`: `P01` `17/17`, `P04` `7/7`, `P05` `24/24` (`3/3` lớp đạt 100%). `C1`: `P04` `7/7`, `P05` `24/24`, riêng `P01` `11/17` (`17 - 11 = 6` test fail ở `LockoutPolicyTest`). |
| Baseline `original`:<br>• `P01`: Line `100.0%`, Branch `100.0%`, Mutation `100.0%` (`18/18`)<br>• `P04`: Line `93.6%`, Branch `85.7%`, Mutation `100.0%` (`14/14`)<br>• `P05`: Line `96.4%`, Branch `100.0%`, Mutation `94.5%` (`52/55`) | `research/results/metrics.csv` (`condition = original`) | `P01`: `1.0000 / 1.0000 / 1.0000 (18/18)`<br>`P04`: `0.9362 → 93.6%`, `0.8571 → 85.7%`, `1.0000 → 100.0% (14/14)`<br>`P05`: `0.9638 → 96.4%`, `1.0000 → 100.0%`, `0.9455 → 94.5% (52/55)`. |
| Deltas của `C2`: `+0.0 pp` trên cả 3 lớp (`P01`, `P04`, `P05`) | `research/results/metrics.csv` & `research/paper/tables.md` | Mọi chỉ số `line_cov`, `branch_cov`, `mutation_score` của `C2` bằng hệt `original` → `(after - before) × 100 = +0.0 pp`. |
| Deltas của `C1` trên `P04`:<br>• Line: `95.5%` (`+1.9 pp`)<br>• Branch: `87.5%` (`+1.8 pp`)<br>• Mutation: `95.5%`, `21/22` (`-4.5 pp`) | `research/results/metrics.csv` (`P04,C1` vs `P04,original`) | • `ΔLine = (0.9552 - 0.9362) × 100 = +1.90 pp → +1.9 pp`<br>• `ΔBranch = (0.8750 - 0.8571) × 100 = +1.79 pp → +1.8 pp`<br>• `ΔMutation = (0.9545 - 1.0000) × 100 = -4.55 pp → -4.5 pp` (`21/22` vs `14/14`). |
| Deltas của `C1` trên `P05`:<br>• Line: `93.1%` (`-3.2 pp`)<br>• Branch: `91.1%` (`-8.9 pp`)<br>• Mutation: `89.3%`, `50/56` (`-5.3 pp`) | `research/results/metrics.csv` (`P05,C1` vs `P05,original`) | • `ΔLine = (0.9314 - 0.9638) × 100 = -3.24 pp → -3.2 pp`<br>• `ΔBranch = (0.9107 - 1.0000) × 100 = -8.93 pp → -8.9 pp`<br>• `ΔMutation = (0.8929 - 0.9455) × 100 = -5.26 pp → -5.3 pp` (`50/56` vs `52/55`). |
| Tăng kích thước dòng code của `C1`: `P04` (`103` → `182` dòng), `P05` (`281` → `388` dòng) | `research/subjects/classes.csv`, `research/llm/outputs/P0{4,5}_C1.java`, `research/LOG.md` | Đếm dòng file gốc vs file refactor C1 (`P01`: `35 → 58`, `P04`: `103 → 182`, `P05`: `281 → 388`). |
| Độ đồng thuận ban đầu giữa 2 người gán nhãn: `100.0%` (`3/3` khớp, `0/3` cần phân xử) | `research/results/label_agreement.csv` (dòng `ALL`) & `research/LOG.md` | `agreed = 3`, tổng hợp nhất = `3` → `3 / 3 = 1.0000 (100.0%)`, `only_uyen = 0`, `only_vy = 0`. |
| Tên model, nhiệt độ, số lần chạy: `gemini-3.8-flash`, `temperature = 0`, `1` run/condition | `research/llm/outputs/summary.json` & `research/LOG.md` | Trường `meta.model = "gemini-3.8-flash"`, `meta.temperature = 0.0`, `meta.run = 1`. |

## 2. Thống kê độ dài từ (Word Count)

- **Mục V (`V. DISCUSSION`)**: **622 từ** văn bản bài báo (**629 từ** tính cả thẻ nguồn `[results/…]` và `[CẦN UYÊN DUYỆT]`) — đạt mục tiêu **550–650 từ** (~0,8 trang IEEE 2 cột).
- **Mục VI (`VI. CONCLUSION AND FUTURE WORK`)**: **214 từ** — đạt mục tiêu **200–250 từ** (~0,3 trang IEEE 2 cột).
