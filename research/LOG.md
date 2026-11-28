# Nhật ký thí nghiệm

Mỗi lần chạy research ghi một entry, **ghi lúc chạy, không ghi sau**. Nhật ký này là nền của
replication package mà ICST yêu cầu: không có nó thì sau 6 tuần không ai lần lại được con số nào
sinh ra từ bản code nào.

Bắt buộc mỗi entry: ngày giờ, model + version chính xác, prompt dùng bản nào, seed, version công cụ,
git sha của code đầu vào, đường dẫn kết quả, và bất thường gặp phải.

---

## Mẫu

```markdown
## 2026-11-06 14:20 — pilot C0 vs C2, Randoop
- Subject: 25 class, danh sách subjects/pilot/classlist.txt (git sha abc1234)
- Code C2: research/llm/out/2026-11-05/ (git sha def5678)
- LLM: gemini-<tên model đầy đủ>, temperature 0, 3 lần/class
- Prompt: research/llm/prompts/c2-rubric.md (git sha def5678)
- Generator: Randoop 4.3.4, --time-limit=60, seed 1/2/3
- JDK: 11.0.25-tem
- JaCoCo: 0.8.13 (agent + cli) · PIT: <ver>
- Máy: 8 core, chạy tuần tự 1 luồng
- Kết quả: out/pilot/summary.csv
- Bất thường: 2 class C2 không compile (ghi trong CSV, cột reason)
```

---

## 2026-11-04 — dựng khung harness

- Chưa chạy thí nghiệm nào. Mới tạo cây thư mục, `measure.sh` và file này.
- Chưa tải công cụ về `tools/`: Randoop, EvoSuite, JaCoCo CLI, PIT, junit-platform-console.
- Chưa có subject nào trong `subjects/` — chờ danh sách class SF110 từ Uyên.
- `measure.sh` **chưa chạy thử lần nào**: xem mục "Chưa kiểm chứng" trong README của repo.

## 2026-11-28 19:07 — baseline PELA (condition = original), JaCoCo + PIT — Vy

- Subject: P01–P05 (5 lớp PELA gợi ý trong RESEARCH_GUIDE mục 4), bộ test cho từng lớp nằm trong
  `research/harness/pela_baseline.sh` (mảng `SUBJECTS`). Code đầu vào: git sha 273d25f, chưa refactor.
- Lệnh: `research/harness/pela_baseline.sh original` (Git Bash, gốc repo).
- JDK: Temurin 21.0.13 · Gradle wrapper 9.8.2 · JaCoCo: plugin Gradle (bản mặc định của Gradle) ·
  JUnit Platform 1.12.2 / Jupiter 5.12.2 · Mockito 5.17.0 (chạy dạng javaagent trong minion PIT).
- PIT 1.30.2 + pitest-junit5-plugin 1.2.3, chạy bằng command line (plugin Gradle hỏng trên Gradle 9,
  xem `backend/build.gradle.kts`). Mutator mặc định (DEFAULTS), `--threads 1`.
  Jar tải từ Maven Central, đã khớp SHA-1; kèm commons-text 1.14.0 + commons-lang3 3.17.0.
- Cách tính: line/branch từ JaCoCo CSV (gộp lớp lồng nhau); mutation_score = detected/total;
  test_strength = detected/(total − no_coverage); detected = KILLED + TIMED_OUT + MEMORY_ERROR (như PIT).
- Kết quả: `research/results/metrics.csv`; báo cáo gốc: `research/out/<id>/original/`.

| id | lớp | line | branch | mutation | strength | killed/total |
|---|---|---|---|---|---|---|
| P01 | LockoutPolicy | 92,9% | 77,3% | 94,4% | 94,4% | 17/18 |
| P02 | AccountStanding | 100% | 100% | 100% | 100% | 3/3 |
| P03 | DuplicatePromptService | — | — | — | — | chưa đo |
| P04 | PromptEmbeddingService | 93,6% | 85,7% | 92,9% | 92,9% | 13/14 |
| P05 | WritingGradingService | 96,4% | 100% | 94,5% | 100% | 52/55 (3 no_coverage) |

- Bất thường:
  - Lần chạy đầu PIT lỗi 3 lần: (1) "Argument list too long" vì classpath dài → chuyển sang
    `--classPathFile`; (2) không tìm thấy main class vì đường dẫn kiểu /d/... → dùng `cygpath -m`;
    (3) `NoClassDefFoundError: org/apache/commons/text/StringEscapeUtils` khi ghi báo cáo → thêm commons-text.
  - P03 chỉ có test tích hợp `RagEmbeddingIT` (Testcontainers, `disabledWithoutDocker = true`). Máy không
    chạy Docker nên test bị skip; lần chạy đầu ghi nhầm 0% → đã thêm kiểm tra "0 test chạy" và ghi là chưa đo.
  - P01: PIT báo line coverage 13/15, JaCoCo 13/14 — hai công cụ đếm dòng khác nhau; bảng dùng số JaCoCo.
  - P02 chỉ có 3 mutant (lớp 38 dòng), mutation score 100% ít ý nghĩa thống kê.
  - Số baseline "line 90%, mutation 75%, test strength 78%" trong RESEARCH_GUIDE mục 9 là số khác
    (không rõ phạm vi/nguồn); không trùng với bảng này, cần hỏi lại trước khi đưa vào bài.

## 2026-11-28 19:35 — script chấm smell, sinh bảng, phiếu gán nhãn — Vy

- Không chạy thí nghiệm mới; không có số mới. Chỉ thêm công cụ cho bước 1, 5 và mục Results.
- `research/harness/score_smells.py`: `score` → `results/smells.csv` + `smells_detail.csv`;
  `agreement` → `results/label_agreement.csv`. Khớp theo NHÓM smell (output_schema của C2 trả tên nhóm,
  không trả mã CTL-x) và lệch ≤ 3 dòng, khớp 1-1. C1 đọc `llm/outputs/<id>_C1_mapped.json` (ánh xạ tay).
  Unit test: `python -I -m unittest discover -s research/harness/tests` — 10/10 pass (dữ liệu giả, thư mục tạm).
  Chưa chạy trên dữ liệu thật: chưa có `labels/` và `llm/outputs/`.
- `research/harness/make_tables.py` → `paper/tables.md`, `paper/tables.tex`, `paper/figures/baseline.svg`
  (+ `delta_C1/C2.svg` khi có số). Đã chạy trên `metrics.csv` thật; đường RQ1/RQ2 chỉ thử bằng dữ liệu giả.
- `research/labels/worksheet_pela.md`: mã nguồn P01–P05 đánh số dòng tại sha 8374eb0, kèm rubric.
- `research/paper/results_draft.md`: nháp mục 4, chỉ có số baseline; RQ1/RQ2 để [TODO].
