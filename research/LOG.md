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

---

> Các entry dưới đây đến từ PR #8 (nhánh `research/baseline-lab4`, gộp vào ngày 2026-11-29). Đó là một harness khác: PIT chạy bằng plugin Gradle qua init script (`research/scripts/`), không phải command line. Số liệu ở `research/results/metrics_gradle_pit.csv`, KHÔNG phải `metrics.csv`. Hai bộ khác cấu hình nên không so trực tiếp được.

## 2026-11-29 — baseline, lần 1 (CHƯA hoàn thành)
- Nhánh: research/baseline, commit 4c0af1f. Docker 29.5.3 chạy.
- Lệnh: `cd backend; .\gradlew.bat cleanTest test jacocoTestReport -I ../research/scripts/jacoco-xml.gradle.kts`
  (lệnh đầu `test` chỉ ra UP-TO-DATE nên chạy lại với cleanTest). Kết quả: BUILD SUCCESSFUL, 436 test, 0 fail, 0 error, 1 skipped. JaCoCo XML được tạo.
- Phát hiện 1: `backend/build.gradle.kts` ở 4c0af1f KHÔNG có plugin pitest, nên `gradlew pitest` không tồn tại. Cấu hình pitest chỉ có ở commit 75b358a (nhánh khác), và ghi chú Lab 4 nói plugin `info.solidsoft.pitest 1.19.0` không chạy được trên Gradle 9.8.2.
- Phát hiện 2: 4c0af1f KHÔNG chứa `AccountStandingTest`, `DuplicatePromptServiceTest` (nằm ở eb0b5e5, nhánh test/van-lab2-lab3, worktree D:/pj/pela-lab4). classes.csv ghi các test này nhưng chúng không có ở commit hiện tại.
- Trạng thái: dừng, chờ người dùng quyết định commit baseline và cách chạy PIT.

## 2026-11-29 — baseline, lần 2 (hoàn thành)
- Quyết định của người dùng: dựng nhánh tạm `research/baseline-lab4` từ 4c0af1f rồi `git merge --no-commit eb0b5e5` (chỉ thêm file test, KHÔNG sửa src/main; merge CHƯA commit). Chạy PIT bằng init script, không sửa build.gradle.kts.
- Commit ghi trong metrics.csv: `4c0af1f+eb0b5e5(uncommitted merge)`.
- Lệnh 1: `gradlew.bat cleanTest test jacocoTestReport -I ../research/scripts/jacoco-xml.gradle.kts` → BUILD SUCCESSFUL, 484 test, 0 fail, 0 error, 1 skipped (log: research/results/gradle_test.log).
- Lệnh 2 (lần chạy đầu, lỗi/hủy): `gradlew.bat pitest -I ../research/scripts/pitest.gradle.kts` với targetTests = com.pela.{identity,rag,writing}.* → 208 test class, treo >12 phút sau khi gửi test cho minion, tôi dừng thủ công. Không có số liệu.
- Lệnh 3: cùng lệnh, targetTests thu hẹp còn *.domain.* / *.application.* (loại *IT, ArchitectureTest, *EvaluationTest) → BUILD SUCCESSFUL 18s, plugin `info.solidsoft.pitest` 1.19.0-rc.3 chạy được trên Gradle 9.8.2 (log: research/results/pitest.log).
  PIT: 99 mutation, killed 87 (88%), no coverage 7, test strength 95%; line coverage lớp bị đột biến 227/236 (96%).
- Lệnh 4: `python -I research/scripts/collect_baseline.py --commit "4c0af1f+eb0b5e5(uncommitted merge)"` → research/results/metrics_gradle_pit.csv (đổi tên khi gộp với research/vy). Tổng per-class khớp PIT: total 99, killed 87.
- Lưu ý: đã sửa test_classes của WritingGradingService trong classes.csv (WritingGradingTest → WritingGradingServiceTest, tên file thật). Cột `loc` giữ nguyên, đếm lại bằng script thô ra 26/27/63/93/245 so với 27/28/65/94/248, chưa đối soát.
- Lưu ý: PIT chỉ nhắm 5 lớp này; "75% / 78%" lần trước không có report nào để đối chiếu (tài liệu Lab 4 ghi chưa có report PIT), nên không so sánh trực tiếp được.

## 2026-11-29 — commit merge
- Theo yêu cầu người dùng: commit merge eb0b5e5 trên research/baseline-lab4 → 2279a34 (chỉ file test, không có research/).
- `gradlew.bat build` → BUILD SUCCESSFUL (các task up-to-date sau lần test trước; 484 test pass, 0 lỗi). Không có lỗi cần sửa.
- Test làm đổi `docs/evaluation/rag/fixtures/question-bank-embeddings.csv` (tác dụng phụ khi chạy test); đã khôi phục bằng git checkout.

## 2026-11-29 — chạy lại trên develop (sau rebase)
- Review: nhánh tách sai gốc → đã `git rebase --onto origin/develop HEAD~1`; còn 1 commit (9 file trong research/). Bản cũ lưu ở nhánh `backup/research-baseline-lab4-old`. Chưa push. Các SHA 4c0af1f, eb0b5e5, 2279a34 trong log cũ không còn dùng; develop (2a4aba3) đã chứa sẵn đủ test của 5 lớp, không cần merge eb0b5e5.
- Commit đo: `2a4aba3` (origin/develop; mã nguồn backend không đổi so với khi đo, nhánh chỉ thêm research/). `metrics_gradle_pit.csv` ghi SHA này, vì SHA commit research đổi theo rebase/amend.
- Lệnh: `gradlew.bat cleanTest build jacocoTestReport -I ../research/scripts/jacoco-xml.gradle.kts` → test CHẠY THẬT (`:test` executed), 557 test, 0 fail, 0 error, 1 skipped (research/results/gradle_build.log, gradle_test.log).
- Lệnh: `gradlew.bat pitest -I ../research/scripts/pitest.gradle.kts` → 99 mutation, killed 87, kết quả giống lần trước.
- PHẠM VI PIT (giữ nguyên cho các lần đo sau): targetClasses = 5 lớp; targetTests = com.pela.identity.domain.*, com.pela.identity.application.*, com.pela.rag.application.*, com.pela.writing.application.*; loại *IT, *IT$*, *ArchitectureTest, *EvaluationTest; threads=4, timeoutConstInMillis=10000, mockito -javaagent. Vì loại *IT nên điểm WritingGradingService có thể thấp hơn nếu IT cũng phủ lớp này (chưa đo thử).
- TIMED_OUT: log PIT có 1 cảnh báo "Minion exited abnormally due to TIMED_OUT"; 1 mutant TIMED_OUT, script tính vào killed (giống "detected" của PIT). Nếu không tính: killed=86/99 (86.9%), strength 86/92 (93.5%). Script nay in số TIMED_OUT/MEMORY_ERROR.

## 2026-11-29 — baseline PELA: đo P03, đo lại P02 (harness command-line PIT) — Vy

- Code đầu vào: git sha 07bc6b9 (develop sau khi merge PR #9), chưa refactor. Nhánh `feature/vy-baseline-p02-p03`.
- Lệnh: `research/harness/pela_baseline.sh original P02 P03` (Git Bash, gốc repo). Công cụ như entry 28/11
  (Temurin 21.0.13, Gradle 9.8.2, PIT 1.30.2 + pitest-junit5-plugin 1.2.3, mutator mặc định, `--threads 1`).
- Đổi bộ test trong `pela_baseline.sh`:
  - P03: `RagEmbeddingIT` (cần Docker, bị skip) → `DuplicatePromptServiceTest` (unit test, có trên develop từ PR #8).
  - P02: thêm `AccountStandingTest` (test riêng của lớp) vào trước `AuthServiceTest`, `AccountAccessServiceTest`.
- Kết quả (`research/results/metrics.csv`, báo cáo `research/out/P02|P03/original/`):

| id | lớp | line | branch | mutation | strength | killed/total |
|---|---|---|---|---|---|---|
| P02 | AccountStanding | 100% | 100% | 100% | 100% | 3/3 (không đổi so với 28/11) |
| P03 | DuplicatePromptService | 96,2% | 100% | 93,3% | 100% | 14/15 (1 no_coverage) |

- Gộp 5 lớp: 105 mutant, phát hiện 99 (94,3%).
- Bất thường / ghi chú:
  - Mutant no_coverage của P03: dòng 35, `EmptyObjectReturnValsMutator` (return `Collections.emptyList` trong
    `duplicates`) — không test nào chạy tới nhánh đó.
  - P03 đo bằng unit test thay vì IT, nên không còn phụ thuộc Docker; lần đo trước (28/11) ghi "chưa đo".
  - Đối chiếu harness Gradle-PIT (PR #8, `metrics_gradle_pit.csv`): P03 cũng 14/15, nhưng line 100% so với 96,2% ở đây
    (khác cách đếm/bộ test: harness đó chạy mọi test trong package).
  - Đã chạy lại `make_tables.py`; `paper/results_draft.md` mục 4.1 cập nhật số 5/5 lớp.

---

# Research log

- 2026-11-29 – Uyên – bắt đầu chọn lớp theo phương án dự phòng (3 lớp PELA) – commit 2a4aba3
- 2026-11-29 – Uyên – tạo research/subjects/classes.csv cho P01–P05 (P01–P03 run=v1, P04–P05 run=deferred) – thành công (5 lớp đều có test, loc 35–281)
- 2026-11-29 – Uyên – chạy baseline test cho P01–P03 (./gradlew test --tests "*<TênLớp>Test") – pass 38/38 (LockoutPolicyTest 17/17, PromptEmbeddingServiceTest 7/7, WritingGradingServiceTest 14/14)
- 2026-11-29 – Uyên – push nhánh research/uyen lên origin – lỗi GH007 (GitHub từ chối push do email commit đang để chế độ riêng tư)
- 2026-11-29 – Uyên – tạo bộ tài liệu gán nhãn ~/Desktop/labeling/{P01..P05,HUONG_DAN}.md và khung rỗng research/labels/P01..P05_uyen.json (commit gốc 2a4aba3) – thành công
- 2026-11-29 – Uyên – đồng bộ mã lớp P01–P05 trong classes.csv và khung nhãn trên nhánh research/uyen-prep theo harness baseline PR #9 (chỉ giữ P01, P04, P05 run=v1; dời P02, P03 deferred ra ngoài repo) – thành công

| Lớp (FQN) | ID cũ (`research/uyen`) | ID mới (theo PR #9) | Trạng thái chạy |
| --- | --- | --- | --- |
| `com.pela.identity.domain.LockoutPolicy` | `P01` | `P01` | `run=v1` (`control`) |
| `com.pela.identity.application.usecase.AccountStanding` | `P04` | `P02` | `run=deferred` |
| `com.pela.rag.application.usecase.DuplicatePromptService` | `P05` | `P03` | `run=deferred` |
| `com.pela.rag.application.usecase.PromptEmbeddingService` | `P02` | `P04` | `run=v1` |
| `com.pela.writing.application.usecase.WritingGradingService` | `P03` | `P05` | `run=v1` |

- 2026-11-29 – Uyên – gán nhãn P01 (LockoutPolicy) – 0 smell; 3 mục xét rồi loại (CTL-1 dòng 27 và 29, CTL-4 dòng 33)
- 2026-11-29 – Uyên – gán nhãn P04 (PromptEmbeddingService) – 1 smell (CPX-1 dòng 60); 2 mục xét rồi loại (OBS-1 dòng 52, OBS-2 dòng 83)
- 2026-11-29 – Uyên – gán nhãn P05 (WritingGradingService) – 2 smell (CPX-1 dòng 163 và 187); 7 mục xét rồi loại (OBS-1 dòng 106, 148, 187; OBS-2 dòng 124, 127, 139, 273)

## 2026-11-29 — Thịnh: pipeline LLM (bước 2) + Methodology/References
- `research/llm/run_llm_review.py` viết lại theo guide mục 5 bước 2: đọc `research/subjects/classes.csv` (nhận cột `path` của file hiện tại hoặc `file_path` theo guide), nối code vào prompt bằng `### CLASS UNDER REVIEW`, model `gemini-3.8-flash`, temperature 0, 1 lần/điều kiện, ghi `llm/outputs/<id>_<C>.json` + `<id>_<C>.java` kèm model, thời gian, SHA-256 prompt/source, số token. Key chỉ đọc từ biến môi trường `GEMINI_API_KEY`.
- `prompt_c2.txt` + `schemas/output_schema.json` khớp rubric guide mục 6: mã CTL-1..4, OBS-1..3, CPX-1 (ngưỡng > 40 dòng, > 6 nhánh); mỗi finding bắt buộc có `code`, `smell`, `line`. `prompt_c1.txt` giữ nguyên (baseline).
- Lệnh: `python -I research/llm/run_llm_review.py --dry-run --out <thư mục tạm>` trên classes.csv hiện tại → 10 prompt (5 lớp × C1/C2), không lỗi. Đầu ra chạy khô không commit.
- CHƯA chạy thật: chưa có `GEMINI_API_KEY` và `google-genai` trên máy chạy. Chưa có output LLM nào.
- `research/paper/`: mục III Methodology (Fig. 1 pipeline, Table II lớp mẫu theo classes.csv, Table III rubric), 19 tài liệu tham khảo IEEE, Table I (10 bài LLM review/refactoring) cho mục II của Uyên. Chỗ tô vàng = chờ số liệu/quyết định.
- Cập nhật sau khi merge PR #12 (classes.csv P01–P05 của Uyên): script đọc cột `file_path`, output mang tên `P0x_<C>`. Chạy khô lại trên classes.csv mới → 10 prompt P01–P05 × C1/C2, không lỗi. Table II trong bài đổi sang ID P01–P05 và `loc` 35/38/74/103/281; bỏ ghi chú "dưới 30 dòng" (do cách đếm cũ). Lần chạy thật đầu tiên dự kiến chỉ các lớp `run=v1`: `--only P01 P04 P05`.

## 2026-11-29 — Thịnh: chạy Gemini thật lần 1 (LỖI)
- Lệnh: `python -I research/llm/run_llm_review.py --only P01 P04 P05` (máy Thịnh, key trong biến môi trường phiên PowerShell).
- Kết quả: P01_C1 → `API_ERROR` sau 2,58 s: `503 UNAVAILABLE – This model is currently experiencing high demand`. Lỗi tạm thời phía Google, không phải lỗi key. Chưa có output LLM hợp lệ nào.
- Sửa script: thử lại khi gặp 503/429/5xx/timeout (`--retries 4`, chờ 20 s × số lần thử), ghi từng lần thử vào `meta.attempts`; lớp đã có câu trả lời (`OK`/`INVALID_OUTPUT`) được giữ nguyên khi chạy lại, trừ khi thêm `--force`. Đã thử bằng Gemini giả: 503 hai lần rồi thành công → 3 lần thử; lỗi 401 không thử lại; 503 liên tục → dừng sau 5 lần.

## 2026-11-29 — Thịnh: chạy Gemini thật lần 2 (hoàn thành, P01/P04/P05)
- Lệnh: `python -I research/llm/run_llm_review.py --only P01 P04 P05 --timeout 300` (máy Thịnh, key trong biến môi trường phiên PowerShell). Lần chạy trước đó (bản script cũ, không thử lại): P01_C1 503, P01_C2 504 DEADLINE_EXCEEDED sau 116,6 s → tăng timeout lên 300 s.
- Kết quả: 6/6 `OK` (model `gemini-3.8-flash`, temperature 0). Thử lại do 503: P04_C1 1 lần, P05_C1 1 lần, P05_C2 2 lần.
  | Lớp | Điều kiện | Thời gian (s) | Token vào/ra | Ghi chú |
  | --- | --- | --- | --- | --- |
  | P01 | C1 | 121,4 | 397 / 792 | code 35 → 58 dòng |
  | P01 | C2 | 104,7 | 1339 / 414 | 0 finding; code giống bản gốc (chỉ khác khoảng trắng) |
  | P04 | C1 | 142,7 | 1199 / 1910 | code 103 → 182 dòng |
  | P04 | C2 | 45,6 | 2141 / 1251 | 0 finding; code giống bản gốc |
  | P05 | C1 | 233,1 | 3922 / 4796 | code 281 → 388 dòng |
  | P05 | C2 | 144,6 | 4864 / 4071 | 0 finding; code giống bản gốc |
- Kiểm tra nhanh (chưa biên dịch): cả 6 file `.java` có `package`, không mất chữ ký public nào so với bản gốc (so bằng regex). Biên dịch + chạy test là bước 3 (Văn).
- Không có key trong thư mục outputs (đã quét chuỗi `AIza`/`AQ.`).
- `research/llm/outputs/` CHƯA commit: chờ Uyên + Vy gán nhãn xong để nhãn không bị ảnh hưởng bởi kết quả LLM. Chưa chạy P02, P03 (`run=deferred`).

## 2026-11-29 — Thịnh: commit output LLM + danh sách thay đổi C1
- Commit `research/llm/outputs/` của lần chạy 2 (P01, P04, P05 × C1/C2, 6/6 OK), sau khi nhãn cuối đã lên develop (PR #14, đồng thuận 3/3). Không có key trong outputs (đã quét `AIza`/`AQ.`).
- Bước 2 (guide): trích danh sách thay đổi của C1 → `outputs/P0x_C1_changes.json` (P01: 6, P04: 7, P05: 12 mục; mỗi gạch đầu dòng của câu trả lời là 1 mục, gạch có 2 thay đổi tách đôi). Mỗi mục có `line` (dòng đầu tiên bị sửa trong lớp gốc) và `method_line` (dòng khai báo method chứa nó); `smell` để trống cho Uyên + Vy ánh xạ (bước 5) rồi lưu thành `P0x_C1_mapped.json`. Đã kiểm tra hash nguồn khớp `source_sha256` của lần chạy.
- Thử bộ chấm của PR #13 (chưa merge) trên worktree tạm: đọc được file bọc của `run_llm_review.py`; C2: TP 0, FP 0, FN 3 → recall 0/3, precision không xác định (C2 không báo finding nào). C1 chờ `_mapped.json`. Không commit `results/smells.csv` (việc của Vy).
- Bài (`research/paper/Paper_Thinh_Methodology_References.docx`): Table II theo bộ test mới của P02, P03 (PR #11); ghi rõ CPX-1 = > 40 dòng **hoặc** > 6 nhánh và quy ước `is_smell: false`; mục D ghi đồng thuận 3/3; mục E ghi ngày chạy, cơ chế thử lại, cách trích thay đổi C1.

## 2026-11-29 — Vy: độ đồng thuận nhãn trên develop
- Lệnh: `python -I research/harness/score_smells.py agreement` trên develop `b865034` (đã có nhãn của Uyên — PR #15, của Vy và nhãn cuối — PR #14).
- Kết quả: `research/results/label_agreement.csv` — P01 0/0, P04 1/1, P05 2/2 → đồng thuận 100%, 0/3 smell cần phân xử (3/3 khớp cùng mã và cùng dòng). P02, P03 chỉ có nhãn của Vy nên bị bỏ qua.

## 2026-11-29 — Uyên: kiểm tra giữ hành vi 6 bản refactor (behavior.csv)
- 2026-11-29 – Uyên – chạy baseline kiểm tra giữ hành vi (original, commit b865034) cho P01, P04, P05 – pass 48/48 (P01 LockoutPolicyTest 17/17, P04 PromptEmbeddingServiceTest 7/7, P05 WritingGradingServiceTest + WritingGradingServiceBranchTest 24/24)
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P01 C1 trên nhánh tạm research/run-P01-C1 – compiles=yes, tests_passed=11/17 (lỗi 6 test UT-AUTH-34..39 do C1 tự đổi message IllegalArgumentException từ "Invalid lockout policy" sang thông báo chi tiết theo từng tham số)
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P01 C2 trên nhánh tạm research/run-P01-C2 – compiles=yes, tests_passed=17/17
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P04 C1 trên nhánh tạm research/run-P04-C1 – compiles=yes, tests_passed=7/7
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P04 C2 trên nhánh tạm research/run-P04-C2 – compiles=yes, tests_passed=7/7
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P05 C1 trên nhánh tạm research/run-P05-C1 – compiles=yes, tests_passed=24/24
- 2026-11-29 – Uyên – kiểm tra giữ hành vi P05 C2 trên nhánh tạm research/run-P05-C2 – compiles=yes, tests_passed=24/24

## 2026-11-29 22:18 — Vy: đo RQ2 (C1, C2) và đo lại baseline trên cùng commit
- Code đầu vào: develop `e9e0a7e`. Mỗi bản refactor được chép đè lên lớp gốc (`research/llm/outputs/P0x_C?.java`), đo bằng `research/harness/pela_baseline.sh <C1|C2> <id>`, rồi khôi phục lớp gốc. Công cụ như entry 28/11 (Temurin 21, Gradle 9.8.2, PIT 1.30.2 command line, mutator mặc định, `--threads 1`).
- Kiểm tra giữ hành vi: theo Uyên (behavior.csv chưa push) — 6/6 biên dịch; C2 pass 3/3 lớp; C1 pass P04 (7/7), P05 (24/24), **P01_C1 trượt 6/17 test** (đổi message của `IllegalArgumentException`). Harness cũng ghi P01/C1 là "There were failing tests" nên không có số coverage/mutation.
- **Baseline đo lại.** Lần đầu đo C2 thấy P01 và P04 cao hơn baseline dù code C2 giống hệt gốc. Nguyên nhân: baseline cũ đo ở `273d25f`, sau đó `LockoutPolicyTest` và `PromptEmbeddingServiceTest` có thêm test (eb0b5e5, 41f22dc). Đã đo lại `original` cho P01–P05 trên `e9e0a7e`, ghi đè dòng cũ trong `metrics.csv`:
  P01 100/100/100% (18/18, trước 17/18), P02 không đổi, P03 không đổi, P04 mutation 100% (14/14, trước 13/14), P05 không đổi. Gộp 5 lớp: 101/105 mutant bị phát hiện (96,2%), 4 no_coverage.
- Kết quả (line / branch / mutation / strength, killed/total):
  | id | original | C1 | C2 |
  |---|---|---|---|
  | P01 | 100 / 100 / 100 / 100, 18/18 | test trượt, không đo | = original |
  | P04 | 93,6 / 85,7 / 100 / 100, 14/14 | 95,5 / 87,5 / 95,5 / 95,5, 21/22 | = original |
  | P05 | 96,4 / 100 / 94,5 / 100, 52/55 | 93,1 / 91,1 / 89,3 / 96,2, 50/56 | = original |
- Δ C1 so với original (điểm %): P04 line +1,9, branch +1,8, mutation −4,5; P05 line −3,2, branch −8,9, mutation −5,3, strength −3,8. C1 thêm code nên mẫu số đổi (P04: 14 → 22 mutant; P05: 55 → 56).
- Bất thường: không có. Báo cáo gốc: `research/out/<id>/{C1,C2,original}/`.

## 2026-11-29 — Vy: quy tắc khớp theo độ hạt cho Complexity (trước khi chấm C1)
- Quyết định: áp dụng **granularity-aware matching**. Dữ liệu gốc giữ nguyên (`line` trong `P0x_C1_changes.json` / `_mapped.json` không sửa). Khi chấm, finding nhóm Complexity được quy về dòng khai báo của method bao quanh nó rồi mới khớp với nhãn; Controllability/Observability vẫn khớp cấp dòng (cùng nhóm, lệch ≤ 3 dòng).
- Lý do: CPX-1 là thuộc tính của cả method và được gán ở dòng khai báo (quy ước gán nhãn 1). Khớp dòng thuần sẽ tạo FN/FP giả, ví dụ P04-1b sửa dòng 94 trong `backfill()` (nhãn ở dòng 60).
- Luật gộp trùng: các finding Complexity cùng quy về một method chỉ tính 1 dự đoán (khoá: lớp, dòng khai báo method, nhóm); bản trùng ghi `DUPLICATE` trong detail, cột `n_merged` trong `smells.csv`, không tính FP.
- Phạm vi method lấy tự động từ mã nguồn gốc (`subjects/classes.csv` → `file_path`) bằng bộ quét ngoặc trong `score_smells.py` (chỉ thư viện chuẩn, không phải parser đầy đủ). Đã đối chiếu trên P01–P05: dòng khai báo khớp `method_line` Thịnh ghi (vd. 60–102 `backfill`, 163–185 `promptVariables`, 187–231 `saveResult`).
- Kiểm tra độ nhạy: `score --strict-lines` tắt cả hai bước, ghi `smells_strict.csv` / `smells_detail_strict.csv` để báo trong bài mức chênh khi khớp dòng thuần.
- Áp dụng cho cả C1 và C2. Chạy lại trên develop `e9e0a7e`: C2 không đổi (TP 0, FP 0, FN 3) ở cả hai chế độ vì C2 không báo finding nào. Unit test: 19/19 pass.

## 2026-11-30 — Uyên: ánh xạ tay 25 thay đổi C1, chấm RQ1 (smells.csv) và viết mục II, V, VI
- 2026-11-30 – Uyên – ánh xạ tay 25 thay đổi C1 (`P0{1,4,5}_C1_mapped.json`) và chạy `score_smells.py score` + `--strict-lines` + `make_tables.py` – C1 (method-level): TP=3, FP=6, FN=0, precision=33,3% (3/9), recall=100,0% (3/3) (`n_unmapped=15`, `n_merged=1`); C1 (`--strict-lines`): TP=1, FP=9, FN=2, precision=10,0% (1/10), recall=33,3% (1/3); C2: TP=0, FP=0, FN=3, recall=0,0%
- 2026-11-30 – Uyên – hoàn thiện bản nháp mục II (Background & Related Work) và điền số liệu thật cho mục V (Discussion & Threats, 622 từ) và mục VI (Conclusion & Future Work, 214 từ) kèm bảng nguồn số `uyen_numbers_sources.md` – thành công


## 2026-12-22 — Thịnh: prompt C3, tham số lặp/đánh số dòng và đợt 1 (C3 × 3 lớp cũ × 3 lần)
- 2026-12-22 – Thịnh – thêm `prompts/prompt_c3.txt` (C2 + CPX-1 "dài > 40 dòng HOẶC > 6 nhánh", bỏ vế trộn hạ tầng; mã gửi kèm số dòng) và tham số `--repeat`, `--first-run`, `--number-lines auto|on|off` cho `run_llm_review.py` (auto = chỉ C3 đánh số; prompt C1/C2 trùng hash với v1) – dry-run thành công
- 2026-12-22 – Thịnh – chạy đợt 1: C3 × P01, P04, P05 × 3 lần (9 lần gọi, gemini-3.8-flash, temperature 0) – 9/9 OK, 0 INVALID_OUTPUT; findings giống nhau ở cả 3 lần: P01 không có, P04 CPX-1@60, P05 CPX-1@163 và CPX-1@187 – khớp đúng mã và dòng với 3/3 nhãn (sơ bộ: precision 3/3, recall 3/3, chưa chạy `score_smells.py`); P01 trả lại mã gốc ở cả 3 lần, mã P04/P05 khác nhau giữa các lần (chưa đo hành vi)

## 2026-12-22 — Vy: `score_smells.py` chấm nhiều lần chạy, C3 và lớp cấy smell
- Thêm C3; đọc `<id>_<C>_run<k>.json` và `<id>_C1_run<k>_mapped.json` (lần 1 của C1, C2 trên lớp cũ là file không hậu tố). `smells.csv` có một dòng mỗi lần chạy, dòng ALL tách lớp cũ và lớp cấy, có tổng `n_unmapped` (OTHER của C1, không tính FP).
- File mới: `smells_recall.csv` (recall theo nhóm; smell cấy tách khỏi CPX-1 tự nhiên, phân biệt qua đầu `reason` "cấy:" / "tự nhiên") và `smells_stability.csv` (Jaccard trung bình giữa các cặp lần chạy, cùng quy tắc khớp ±3 dòng / cấp method).
- C1 chưa ánh xạ hoặc còn mục trống: `PENDING_MAPPING`, không chấm (trước đây dùng tạm file gốc).
- Chạy `score`, `score --strict-lines`, `make_tables.py`: C1, C2 v1 không đổi. C3 trên lớp cũ: TP 3, FP 0, FN 0 ở cả 3 lần, Jaccard 1,0 (cả hai chế độ khớp). Lớp cấy chưa có output; mới thử bằng output giả lập ngoài repo. Unit test: 25/25 pass.

## 2026-12-22 — Vy: đo hành vi, coverage và mutation cho 9 bản C3 (đợt 1)
- Script mới `measure_refactor.sh` (chép từng bản đè lên lớp gốc, biên dịch, chạy `pela_baseline.sh`, khôi phục lớp gốc) và `record_behavior.py` (đọc JUnit XML, ghi `behavior.csv`). Lệnh: `research/harness/measure_refactor.sh C3 "1 2 3" P01 P04 P05`, chạy tuần tự. Công cụ như entry 29/11 (Temurin 21.0.13, PIT 1.30.2, `--threads 1`).
- `backend/` không đổi so với `e9e0a7e` nên dùng lại dòng `original` trong `metrics.csv`, không đo lại.
- Kết quả: 9/9 biên dịch, 9/9 qua toàn bộ test cũ (condition ghi là `C3_run<k>`):
  | id | lần | line / branch / mutation / strength | killed/total |
  |---|---|---|---|
  | P01 | 1, 2, 3 | 100 / 100 / 100 / 100 (= original) | 18/18 |
  | P04 | 1 | 94,7 / 87,5 / 100 / 100 | 20/20 |
  | P04 | 2 | 94,3 / 87,5 / 100 / 100 | 19/19 |
  | P04 | 3 | 94,8 / 88,9 / 100 / 100 | 22/22 |
  | P05 | 1 | 96,8 / 100 / 95,7 / 100 | 66/69 |
  | P05 | 2 | 96,7 / 100 / 95,5 / 100 | 64/67 |
  | P05 | 3 | 96,6 / 100 / 95,2 / 100 | 59/62 |
- Mutation P05 tăng 0,6–1,1 điểm là do mẫu số lớn hơn (vẫn 3 mutant no_coverage), không phải test tốt hơn.
- `make_tables.py`: bảng RQ2 thêm C3 và cột Killed/Total; hình mới `figures/delta_mutation.svg` (Fig. 2). `section4_draft_en.md`: thêm C3 vào IV-A, IV-D, IV-E, IV-F.
- Lưu ý: prompt C3 viết sau khi biết C2 bỏ sót 3 smell của chính các lớp này (đã ghi vào Threats).

## 2026-12-22 — Uyên: duyệt chéo nhãn cấy smell (P01s, P04s, P05s)
- Đọc 12 smell cấy và diff với bản gốc: 12/12 đồng ý. Lần 1 (bc95e03) phát hiện nhãn sai định dạng và thiếu 3 CPX-1 tự nhiên; Văn đã sửa trước khi merge PR #22.
- Giữ một nhãn CTL-1 ở P01s dòng 32 (UUID sinh ra không được dùng) và OBS-3 ở P04s dòng 102.
- P05s selectWords() sau khi thêm catch: 35 dòng, 3 nhánh, không phải CPX-1.
- Có dùng agent AI để đối chiếu trước; người duyệt tự đọc và quyết định cuối.

## 2026-12-22 — Thịnh: đợt 2 (lớp cấy smell × C1, C2, C3 × 3 lần; C1, C2 lớp cũ thêm 2 lần)
- 2026-12-22 – Thịnh – chạy C1, C2 × P01, P04, P05 lần 2–3 (12 lần gọi; 5 lần đầu lỗi 429 hết quota, chạy bù bằng key nhóm) và C1, C2, C3 × P01s, P04s, P05s × 3 lần (27 lần gọi), gemini-3.8-flash, temperature 0 – 38/39 OK theo định dạng (chưa xét biên dịch), 1 INVALID_OUTPUT (`P04s_C2_run2`: JSON hỏng, không chạy lại theo quy trình)
- 2026-12-22 – Thịnh – chấm thử `score_smells.py score` (không commit `results/`, phần của Vy):
  - Lớp cấy, C3: precision 100%, recall 15/15, 14/15, 14/15 (sót CPX-1@164 của P05s ở lần 2, 3).
  - Lớp cấy, C2: recall 6/15, 4/10, 6/15. Lần 2 không tính P04s (INVALID_OUTPUT); nếu coi là bỏ sót thì 4/15 (26,7%). Lần 3 có 1 TP trùng ngẫu nhiên (OBS-2@231 của P05s, nhãn đúng 261, khớp nhầm OBS-3@230); bỏ TP này thì 5/15 (33,3%).
  - C2 báo đúng mã smell nhưng lệch dòng vì mã gửi không đánh số: P04s lệch 2–10 dòng, P05s lệch 10–37 dòng (ví dụ `P05s_C2_run2` báo 88, 196, 198, 224; nhãn 101, 228, 230, 261).
  - CPX-1 tự nhiên với C2: 0/8 theo quy tắc khớp vị trí; 1/8 nếu chỉ xét nhận đúng smell (`P04s_C2_run3` nêu `backfill()` nhưng ghi dòng 57 thay vì 61, bị tính FP + FN).
  - Lớp cũ, C2 lần 2–3: vẫn 0 finding. C1 chờ Uyên ánh xạ tay (15 file).
- 2026-12-22 – Thịnh – lưu ý cho bước đo hành vi (theo review của Vy):
  - C1 đổi tên lớp ở cả 9 bản lớp cấy: P01s → `LoginLockoutPolicy`, P04s → `WritingPromptEmbeddingService`, P05s → `GradeWritingService`; chép đè lên `P0xs.java` sẽ lỗi biên dịch chỉ do tên file.
  - 3 bản OK định dạng nhưng không biên dịch (javac 21, classpath backend, file đúng tên lớp): `P05s_C3_run1` (`getLogger(P05s)` thiếu `.class` dòng 68; kiểu `GradingResponse.AiIssueResponse` không tồn tại dòng 240), `P04s_C2_run3` (method static `rateLimited()` trùng accessor của record, dòng 134), `P05s_C1_run1` (khai báo record sai cú pháp `int taskAchievement()`, dòng 401). Chưa chạy test hành vi.
- 2026-12-22 – Thịnh – trích danh sách thay đổi C1 từ phần tóm tắt của câu trả lời cho 15 lần chạy mới (`P0{1,4,5}s_C1_run{1,2,3}_changes.json`, `P0{1,4,5}_C1_run{2,3}_changes.json`, cùng định dạng v1, 6–10 thay đổi mỗi file, `smell = null`); `line`/`method_line` theo file đã gửi (lớp cấy: `research/subjects/seeded/P0xs.java`), đã kiểm hash nguồn khớp `source_sha256` và mọi mốc dòng trỏ đúng method – chờ Uyên ánh xạ thành `_mapped.json`

## 2026-12-22 — Văn: gán mã độc lập các thay đổi C1 trên lớp cấy smell (P01s, P04s, P05s)
- Điền cột `mã` (`CTL-x`, `OBS-x`, `CPX-1`, `none`) và `ghi chú` vào 3 bảng gán mã bản 2 tại `research/llm/mapping_draft/van/{P01s,P04s,P05s}.md` (kèm `bo_sot.md`), trên 44 dòng bảng gộp từ 70 mục gốc trong `P0{1,4,5}s_C1_run{1,2,3}_changes.json` (commit `915bdf7`):
  - `P01s` (8 dòng): 4 mục thuộc rubric (`CTL-1` STT 2, `OBS-2` STT 3, `CTL-2` STT 4, `OBS-3` STT 5 — cả 3 run đều sửa đủ 4 smell cấy) và 4 dòng `none` (đổi tên record, `requireNonNull`, tách message constructor).
  - `P04s` (17 dòng): 7 dòng thuộc rubric (`CTL-1` STT 2, `OBS-2` STT 3, `OBS-3` STT 4 ở cả 3 run; `CPX-1` STT 5–7 ở run 1 và STT 8 ở run 2; `CTL-2` dòng 62 không có thay đổi nào của C1 xử lý) và 10 dòng `none` (đổi tên lớp/field/biến, `private` hằng, `requireNonNull`, constructor dự phòng).
  - `P05s` (19 dòng): 13 dòng thuộc rubric (`CTL-1` STT 2, `OBS-3` STT 3, `OBS-2` STT 4, `CTL-2` STT 5 ở cả 3 run; `OBS-2` STT 7, 8, 17 cho hẹp `catch`/log fallback ở `zoneOf` và truyền `e` vào `log.error` theo quy ước đợt 1; `CPX-1` STT 10–12, 14–15, 18 cho các mục tách helper) và 6 dòng `none` (đổi tên lớp, guard null đầu `zoneOf`, hằng `DEFAULT_ZONE`, record DTO lồng, `private` hằng, `Optional.isEmpty()`).
- Chưa sinh `*_mapped.json` để đối chiếu đồng thuận độc lập với phiếu của Uyên trước khi chốt nhãn ánh xạ cuối.

## 2026-12-22 — Uyên + Văn: chốt ánh xạ C1 trên lớp cấy smell (P01s, P04s, P05s)
- Uyên và Văn gán mã riêng trên cùng bảng bản 2 (44 dòng gộp từ 70 mục của `P0{1,4,5}s_C1_run{1,2,3}_changes.json`): `research/llm/mapping_draft/uyen/` và `research/llm/mapping_draft/van/`.
- Đồng thuận trước khi chốt: 40/44 theo mã, 43/44 theo nhóm (P01s 8/8 và 8/8; P04s 17/17 và 17/17; P05s 15/19 và 18/19).
- 4 dòng phải bàn, đều ở P05s; 1 dòng khác nhóm (STT 15, chốt `none`: code run 2 không có thay đổi tương ứng, chỉ tính khi code thật sự đổi). STT 7, 8, 17 (`OBS` / `OBS-2`) chốt `OBS`. Lý do ghi ở `research/llm/mapping_draft/disagreements.md`.
- Quy tắc a (chốt trước khi chấm): finding CTL/OBS đặt ở dòng thể hiện smell theo quy ước gán nhãn 1 (OBS-2 ở dòng catch, OBS-3 ở dòng println, CTL ở dòng gọi). Chỉ 2 dòng phải đổi so với bảng: P01s STT 3 (21 → 25) và STT 5 (38 → 39).
- Quy tắc b: các phần tách từ cùng một mục gốc, cùng run, cùng method và cùng nhóm chỉ là một finding, change_id còn lại ghi ở `merged_from` (88 phần → 82 finding; gộp P04s run 1 5a+5b+5c, P04s run 3 5a.1+5a.3, P05s run 1 6b+6c, P05s run 2 6b+6a và 7a.1+7a.2). Tỉ lệ đồng thuận tính trên 44 dòng, trước quy tắc b.
- Sinh 9 file `research/llm/outputs/P0{1,4,5}s_C1_run{1,2,3}_mapped.json`: đủ 70/70 mục gốc (tính cả `merged_from`), không mục nào thiếu `smell`; `smell` là tên nhóm hoặc `none`, giữ `code`, `change_id`, `method`, `reason`, `line` là số nguyên.
- 61 thay đổi C1 có trong code nhưng C1 không tự liệt kê (`research/llm/mapping_draft/van/bo_sot.md`) không đưa vào ánh xạ nên không tính.
- Có dùng trợ lý AI để lập bảng, kiểm tra mã và gợi ý phương án cho 4 dòng bất đồng; mã chốt do Uyên và Văn quyết định.

## 2026-12-22 — Vy: chấm đợt 2 (C2, C3 trên lớp cấy; C2 lần 2–3 trên lớp cũ)
- Lệnh: `score_smells.py score`, `score --strict-lines`, `make_tables.py` trên develop `915bdf7`. Unit test 26/26 pass.
- Lớp cấy, 12 smell cấy (recall lần 1 / 2 / 3): C3 12/12, 12/12, 12/12; C2 6/12, 4/8, 6/12 (lần 2 không có `P04s_C2_run2`, INVALID_OUTPUT; coi là bỏ sót thì 4/12).
- Lớp cấy, 3 CPX-1 tự nhiên: C3 3/3, 2/3, 2/3 (sót `promptVariables()` của P05s); C2 0/3, 0/2, 0/3.
- Lớp cấy, FP: C3 0 ở cả 3 lần; C2 6, 4, 7. Khớp với lần chấm thử của Thịnh.
- Thêm cột `tp_code`, `recall_code` trong `smells_recall.csv` (đúng mã, bỏ qua dòng; chỉ là phép kiểm tra độ nhạy): C2 nêu đúng mã 32/32 smell cấy ở các lần chấm được, nên recall 50% chủ yếu do ghi sai dòng (mã gửi cho C2 không đánh số dòng). CPX-1 tự nhiên: C2 chỉ 1/8.
- Độ ổn định (Jaccard): C3 1,0 ở 5 lớp, 0,89 ở P05s; C2 1,0 ở lớp cũ và P01s, 0,80 ở P04s (2 lần), 0,25 ở P05s. `smells_strict.csv` của lớp cấy giống `smells.csv`.
- `make_tables.py` thêm bảng recall lớp cấy (bảng VII) và bảng độ ổn định; `section4_draft_en.md` thêm phần lớp cấy.
- C1 chưa chấm ở bước này (chờ ánh xạ), xem mục 23/12 bên dưới.

## 2026-12-23 — Vy: chấm C1 trên lớp cấy
- Dùng 9 file `P0{1,4,5}s_C1_run{1,2,3}_mapped.json` của Uyên + Văn (PR #27, develop `f0c737a`). Lệnh như entry trước. Số C2, C3 không đổi.
- Smell cấy: 11/12 ở cả 3 lần (luôn sót CTL-2 dòng 62 của P04s). CPX-1 tự nhiên: 3/3, 2/3, 1/3.
- Mọi nhãn (TP/FP/FN): 14/2/1, 13/1/2, 12/3/3 → precision 87,5 / 92,9 / 80,0%, recall 93,3 / 86,7 / 80,0%. `n_unmapped`: 12, 12, 13.
- `--strict-lines`: recall 11/15 ở cả 3 lần; precision 68,8 / 78,6 / 73,3%.
- Jaccard: P01s 1,0; P04s 0,83; P05s 0,76.
- Lưu ý khi so sánh: dòng của C1 do người ánh xạ đặt, dòng của C2 do LLM tự báo, nên không so trực tiếp recall C1 với C2 (đã ghi trong bài).
- 6 file ánh xạ C1 lần 2–3 trên lớp cũ: xem entry dưới.

## 2026-12-23 — Vy: ánh xạ (bản nháp do AI) và chấm C1 lần 2–3 trên lớp cũ
- 39 mục của `P0{1,4,5}_C1_run{2,3}_changes.json` do Claude (AI) ánh xạ theo `mapping_draft/quy_uoc_cu.md`, đã đối chiếu với code C1, giữ nguyên `line` và `change_id`, không tách mục (cùng độ hạt với lần 1). KHÔNG phải ánh xạ độc lập của Uyên/Văn; trong file ghi `mapped_by: Claude (AI draft)`, `review_status`. Vy duyệt ngày 23/12, không đổi mục nào.
- 2 mục phải phán đoán (có `mapping_note`): P04 run 2 mục 2a (Complexity, không ảnh hưởng điểm); P05 run 3 mục 3 (none; nếu gán Complexity thì thêm 1 FP, precision lần 3 còn 3/9).
- Kết quả TP/FP/FN: lần 2 2/5/1 (precision 28,6%, recall 66,7%), lần 3 3/5/0 (37,5%, 100%); lần 1 không đổi 3/6/0. `n_unmapped` 11 và 10. `--strict-lines`: 2/7/1 ở cả hai lần.
- Jaccard qua 3 lần: P01 1,0; P04 0,78; P05 0,87. Không còn `PENDING_MAPPING`.
