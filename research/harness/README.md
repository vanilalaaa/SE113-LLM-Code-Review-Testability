# research/harness — đo coverage và mutation cho test sinh tự động

Chủ: Vy. Đây là khâu "harness" trong phân công: chạy bộ sinh test, đo, rồi xuất CSV cho Văn phân tích.

## Vì sao không dùng Gradle để đo

Test do Randoop và EvoSuite sinh nằm ngoài source set của project, nên `./gradlew jacocoTestReport`
không thấy chúng. Phải gọi JaCoCo agent và JaCoCo CLI trực tiếp, và gọi PIT qua command line.

Hai đường đo tách biệt hoàn toàn:

| | SE113 (PELA) | Research (SF110) |
|---|---|---|
| Test | viết tay, JUnit 5 | Randoop / EvoSuite sinh |
| Chạy | `./gradlew test` | `java` + JaCoCo agent |
| Coverage | plugin `jacoco` | `jacocoagent.jar` + `jacococli.jar` |
| Mutation | plugin `info.solidsoft.pitest` | PIT qua `MutationCoverageReport` |
| Đầu ra | `backend/build/reports/` | `out/**/coverage.csv`, `out/**/pit/` |

## Chuẩn bị

```
tools/
  randoop-4.3.4/randoop-all-4.3.4.jar
  evosuite-1.2.0.jar
  evosuite-standalone-runtime-1.2.0.jar
  jacocoagent.jar                        # trong bộ jacoco-<ver>.zip
  jacococli.jar                          # trong bộ jacoco-<ver>.zip
  junit-platform-console-standalone.jar
  pitest-<ver>.jar  pitest-entry-<ver>.jar
```

Randoop chạy được Java 8–17 trở lên. EvoSuite 1.2.0 cần JDK 8/11 — dùng Docker image
`evosuite/evosuite:1.2.0-java-11` để không phải cài thêm JDK trên máy.

Ghi đúng số version của mọi công cụ vào `../LOG.md`: replication package của ICST cần chúng.

## Thư mục

```
subjects/<project>/classes      # .class hoặc jar của code cần test
subjects/<project>/lib          # jar phụ thuộc
subjects/<project>/CLASSPATH    # 1 dòng, classpath đầy đủ
subjects/<project>/classlist.txt
subjects/<project>/targets.txt  # pattern targetClasses cho PIT
gen/<subject>/<cond>/<gen>/seed<n>/   # test đã sinh (.java)
out/<subject>/<cond>/<gen>/seed<n>/   # jacoco.exec, coverage.csv, pit/
```

Bốn chiều `subject / condition / generator / seed` phải là bốn mức thư mục. Ghép phẳng tên file
thì sau này không lần lại được con số nào từ lần chạy nào.

## Chạy

```bash
./measure.sh pilot c0 randoop 1
```

Xem `measure.sh` cho từng bước. Ba chỗ dễ sai, đã xử lý trong script:

- `|| true` sau lệnh chạy test: test Randoop sinh ra có thể fail, điều đó không làm hỏng phép đo
  coverage. Không có nó thì `set -e` làm script chết giữa đường.
- `append=false` cho JaCoCo agent: thiếu nó thì file `.exec` tích lũy qua các lần chạy, coverage
  của seed 3 bị lẫn seed 1 và 2. Số vẫn "trông hợp lý", chỉ là cao hơn thật.
- Mỗi lần chạy một thư mục riêng.

## File CSV giao cho Văn

Chốt đúng các cột này với Văn trước khi viết script gom — đây là "giao diện giữa các khâu".

```
subject,class,condition,generator,seed,
line_cov,branch_cov,mutation_score,n_tests,n_mocks,gen_time_s,reason
```

Văn chạy Wilcoxon signed-rank theo từng cặp, nên cần **cùng một class xuất hiện ở mọi điều kiện**:
class nào thiếu một điều kiện thì cả cặp bị loại. Vì vậy script phải ghi cả dòng thất bại kèm cột
`reason`, không bỏ qua im lặng.

## Baseline PELA (RESEARCH_GUIDE bước 4) — `pela_baseline.sh`

Đo JaCoCo + PIT cho các lớp PELA bằng test viết tay có sẵn, cùng một bộ test cho cả hai công cụ.

1. Đặt jar vào `tools/` (không commit, đã có trong `.gitignore`), tải từ Maven Central:
   `org.pitest:pitest`, `pitest-entry`, `pitest-command-line` 1.30.2; `org.pitest:pitest-junit5-plugin` 1.2.3;
   `org.apache.commons:commons-text` 1.14.0; `commons-lang3` 3.17.0 (có sẵn trong cache Gradle).
2. Chạy từ gốc repo (Git Bash): `research/harness/pela_baseline.sh original` hoặc chỉ vài lớp:
   `research/harness/pela_baseline.sh original P01 P04`.
3. Sau khi Văn thay lớp bằng code refactor trên nhánh tạm `research/run-<id>-<C>`, chạy lại với
   condition `C1`/`C2`: `research/harness/pela_baseline.sh C2 P01`. Dòng cùng (id, condition) được ghi đè.

Classpath test lấy qua init script `gradle/print-classpath.init.gradle.kts`, không sửa build file.
Test bị skip hết (vd. thiếu Docker cho Testcontainers) thì dòng được ghi kèm `reason`, không ghi số 0.

## Đo các bản refactor theo lần chạy — `measure_refactor.sh`

`research/harness/measure_refactor.sh C3 "1 2 3" P01 P04 P05` (Git Bash, gốc repo): với mỗi bản, kiểm tra biên dịch, chạy test
cũ, đo JaCoCo + PIT, rồi khôi phục lớp gốc. Ghi `results/behavior.csv` và `results/metrics.csv` với condition `C3_run<k>`.
Đừng sửa `backend/` hay đổi nhánh khi script đang chạy.

## Chấm smell và sinh bảng

- `python -I research/harness/score_smells.py agreement` — đồng thuận Uyên/Vy (`labels/<id>_uyen.json`, `_vy.json`).
- `python -I research/harness/score_smells.py score` — so `labels/<id>.json` với từng lần chạy của C1, C2, C3:
  - C2, C3: `llm/outputs/<id>_<C>_run<k>.json`; C1: `<id>_C1_run<k>_mapped.json` (văn bản tự do, phải ánh xạ tay sang
    `{"findings":[{"smell":"OBS-2","line":41,"reason":"..."}]}`, `line` theo đúng file lớp đã gửi cho LLM; mục ngoài
    rubric ghi `"OTHER"` hoặc `"none"`, không để trống). Lần 1 của C1, C2 trên lớp cũ là file không hậu tố.
  - `results/smells.csv`: một dòng mỗi lần chạy; `ALL` tách lớp cũ (`original`) và lớp cấy (`seeded`); `n_unmapped` là
    số mục OTHER (không tính FP). `n_classes` nhỏ hơn 3 nghĩa là còn thiếu output.
  - `results/smells_recall.csv`: recall theo nhóm smell; 12 smell cấy là các dòng `origin=seeded, group=ALL`.
  - `results/smells_stability.csv`: độ ổn định giữa các lần chạy (`identical`, `jaccard`).
  - C1 chưa ánh xạ xong thì ghi `PENDING_MAPPING` trong `smells_detail.csv` và không chấm.
- `python -I research/harness/make_tables.py` — bảng Markdown/LaTeX và SVG trong `research/paper/`.
- `results/behavior.csv` (Văn) cần các cột: `id,condition,compiles,tests_passed,tests_total,error`.
