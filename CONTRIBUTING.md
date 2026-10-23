# Contributing Guide — SE113 · LLM-Assisted Code Review for Testability

Mini app minh chứng: **Date Checker (Java)**. Đây là môn **Kiểm chứng phần mềm**, nên
**test là sản phẩm chính** — mọi thay đổi vào mã nguồn phải đi kèm test.

## Prerequisites

- **JDK 17** (Temurin/OpenJDK)
- **Maven 3.9+** (hoặc dùng wrapper `./mvnw` nếu repo có)
- **Git**
- IDE: **IntelliJ IDEA** (khuyến nghị) hoặc VS Code + *Extension Pack for Java*
- (Tùy chọn, phần nghiên cứu) API key của một LLM nếu chạy module LLM-review — **không commit key**

## Tech Stack

| Hạng mục | Lựa chọn |
|----------|----------|
| Ngôn ngữ | Java 17 |
| Build | Maven |
| Unit test | JUnit 5 (Jupiter) |
| Mock | Mockito |
| Coverage | JaCoCo |
| Mutation testing | PIT (pitest) |
| CI | GitHub Actions |
| GUI | Java Swing |
| App minh chứng | Date Checker (`DateUtils`, `InputValidator`, `DateCheckerFrame`) |

Phiên bản cụ thể trong `pom.xml`. **Không nâng version giữa sprint.**

## Git Workflow

### Branch Strategy

```text
main                      ← Bản nộp (protected, chỉ merge từ develop qua PR)
  │
develop                   ← Nhánh tích hợp (protected, merge qua PR)
  │
feature/{tên}-{mô tả}     ← Tính năng / tài liệu mới
bugfix/{tên}-{mô tả}      ← Sửa lỗi
hotfix/{mô tả}            ← Sửa gấp trên main
```

`{tên}` = tên thành viên: `van`, `uyen`, `vy`, `thinh`.
Ví dụ: `feature/uyen-lab1-testcases`, `feature/van-mutation`, `feature/thinh-dataflow`.

### Quy trình làm việc

```bash
# 1. Clone repo (lần đầu)
git clone <repo-url>
cd SE113-LLM-Code-Review-Testability

# 2. Luôn bắt đầu từ develop mới nhất
git checkout develop
git pull origin develop

# 3. Tạo branch mới (đúng quy ước)
git checkout -b feature/vy-branch-coverage

# 4. Code + test, commit thường xuyên
git add .
git commit -m "test(core): add branch coverage cases for dayInMonth"

# 5. Push branch lên remote
git push origin feature/vy-branch-coverage

# 6. Tạo Pull Request trên GitHub
#    - Base: develop   |   Compare: feature/vy-branch-coverage
#    - Tag ít nhất 1 reviewer (KHÔNG phải tác giả)
#    - Đợi CI (build + test) xanh

# 7. Sau khi PR được merge, dọn branch local
git checkout develop
git pull origin develop
git branch -d feature/vy-branch-coverage
```

### Commit Message Convention

Format: `type(scope): message`

| Type | Mô tả |
|------|-------|
| `feat` | Tính năng / chức năng mới của app |
| `fix` | Sửa lỗi |
| `test` | Thêm/sửa test (dùng nhiều nhất ở môn này) |
| `refactor` | Tối ưu code (không đổi hành vi) |
| `docs` | Tài liệu (SRS, Test Plan, README…) |
| `style` | Format code, không đổi logic |
| `chore` | Cập nhật Maven, lib, cấu hình |
| `ci` | Cập nhật GitHub Actions / pipeline |

Scope gợi ý: `core` (DateUtils), `validator`, `gui`, `test`, `srs`, `testplan`, `ci`, `docs`.

Ví dụ:
```text
feat(core): add year-range guard in checkDate
test(core): add BVA cases for 28/29/30/31 day boundaries
docs(srs): add activity diagram for date validation flow
chore: bump junit-jupiter to 5.10.2
```

### Code Review Checklist

Trước khi tạo PR, tự kiểm tra:
- [ ] `mvn test` **pass toàn bộ**, build xanh
- [ ] Có **test đi kèm** thay đổi (happy path + biên + trường hợp lỗi)
- [ ] **Coverage không giảm** dưới ngưỡng nhóm (branch ≥ 85% cho package `app`)
- [ ] Nếu đụng `core` → đã chạy **mutation (PIT)** và không để mutant sống vô cớ
- [ ] Logic nghiệp vụ **không nằm trong GUI** (`DateCheckerFrame` chỉ gọi `InputValidator`)
- [ ] Không nuốt exception; lỗi nhập trả `ValidationException` có thông báo rõ
- [ ] Không magic number vô nghĩa; hằng số đặt `static final` có tên
- [ ] Mỗi test method có `@DisplayName` mô tả rõ

Mỗi PR cần **ít nhất 1 reviewer (không phải tác giả) approve** trước khi merge.

## Getting Started

### 1. Mở project

```text
IntelliJ IDEA → Open → chọn thư mục repo (có pom.xml) → đợi Maven import xong.
```

### 2. Chạy test + xem coverage

```bash
mvn -q test
# Báo cáo coverage: target/site/jacoco/index.html
```

### 3. Chạy mini app

```bash
mvn -q compile
java -cp target/classes app.Main 29 2 2024   # -> 29/02/2024 is a VALID date
java -cp target/classes app.Main             # -> mở cửa sổ GUI
```

## Project Structure

```text
SE113-LLM-Code-Review-Testability/
├── pom.xml                         # JUnit5 + JaCoCo + PIT
├── CONTRIBUTING.md
├── README.md
├── .github/
│   ├── workflows/ci.yml            # build + test tự động mỗi push/PR
│   └── pull_request_template.md
├── docs/                           # SRS, Test Plan, Test Spec, testcase, báo cáo
└── src/
    ├── main/java/app/
    │   ├── DateUtils.java           # dayInMonth, checkDate, isLeapYear  (Lab2/3)
    │   ├── InputValidator.java      # validation input                  (Lab1)
    │   ├── DateCheckerFrame.java     # GUI Swing                         (Lab1)
    │   └── Main.java
    └── test/java/app/
        ├── DateUtilsTest.java        # EP/BVA + branch (Vy)
        ├── CheckDateTest.java        # EP/BVA + branch
        └── InputValidatorTest.java   # validation + data-flow (Thịnh)
```

**Quy tắc:** GUI chỉ gọi `InputValidator`; `InputValidator` gọi `DateUtils`; `DateUtils` là
thuật toán thuần (không I/O, không trạng thái) để dễ test — giữ đúng nguyên tắc *design for testability*.

## Development Workflow

### Thêm/sửa một hàm trong `core`

1. Viết/đổi hàm trong `DateUtils` hoặc `InputValidator` (giữ hàm thuần, nhánh rõ ràng).
2. **Viết test đi kèm ngay** — dùng kỹ thuật phù hợp (EP/BVA, phủ nhánh, data-flow).
3. `mvn -q test` → kiểm tra xanh + mở `target/site/jacoco/index.html` xem coverage.
4. Nếu đụng `core`, chạy mutation và diệt mutant sống:
   ```bash
   mvn org.pitest:pitest-maven:mutationCoverage
   # Báo cáo: target/pit-reports/index.html
   ```

### Phân công kỹ thuật (để trình bày video, mỗi người 1 kỹ thuật)

| Thành viên | Kỹ thuật | Áp vào |
|-----------|----------|--------|
| Uyên | Equivalence Partitioning + BVA (blackbox) | Lab1 — testcase ngày/validation |
| Vy | Statement & Branch coverage (whitebox) | Lab2 — `dayInMonth` |
| Thịnh | Data-flow testing (whitebox, def-use) | Lab2/3 — `checkDate` |
| Văn | Mutation testing (whitebox) | Lab2/3 — toàn bộ suite |

## Testing (BẮT BUỘC)

Khác với các môn khác, ở đây **test là deliverable chính**:
- Mỗi hàm `public` trong `core` phải có test.
- Mỗi test có `input` / `expected` rõ, đặt tên mô tả.
- **Ngưỡng nhóm đặt:** branch coverage ≥ **85%** (package `app`), mutation score mục tiêu ≥ **70%**
  (điều chỉnh theo thống nhất nhóm; ghi lại trong Test Plan).

```bash
mvn -q test                                      # JUnit + JaCoCo
mvn org.pitest:pitest-maven:mutationCoverage     # PIT mutation
```

## Code Style

- Tuân thủ [Google Java Style](https://google.github.io/styleguide/javaguide.html).
- Format trước commit (IntelliJ: `Ctrl+Alt+L` / `Cmd+Option+L`).
- **100% UI bằng Swing** cho mini app; GUI không chứa logic nghiệp vụ.
- Mọi logic nằm ở `core`/`validator` để test được; không rải logic trong GUI/Main.
- Đặt tên: lớp **danh từ** (`DateUtils`, `InputValidator`), hàm **động từ** camelCase (`checkDate`,
  `dayInMonth`), hằng số `UPPER_SNAKE` (`static final int MAX_YEAR = 9999`).
- **Javadoc** cho mọi public method trong `core`.
- Không nuốt exception; lỗi nhập → `ValidationException` với thông báo rõ ràng.
- Test method dùng `@DisplayName`; ưu tiên `@ParameterizedTest` cho bộ ca kiểm thử.

## Definition of Done

Một đầu việc chỉ coi là **Done** khi:

- [ ] Code merged vào `develop` qua PR đã review (≥1 approver khác tác giả)
- [ ] `mvn test` xanh, không warning lint nghiêm trọng, CI xanh
- [ ] **Có test đi kèm** (happy path + ≥2 ca biên: biên ngày/tháng/năm, nhập sai kiểu)
- [ ] Coverage không giảm dưới ngưỡng; đụng `core` → có mutation report kèm
- [ ] Nếu là tài liệu (SRS/Test Plan/Test Spec…) → đúng template, có truy vết yêu cầu, đã review chéo
- [ ] Minh chứng đính kèm trong PR (ảnh JaCoCo/PIT hoặc link báo cáo)

## Commands Reference

| Command | Mô tả |
|---------|-------|
| `mvn -q test` | Chạy JUnit + sinh báo cáo JaCoCo |
| `mvn org.pitest:pitest-maven:mutationCoverage` | Chạy mutation (PIT) |
| `mvn -q compile` | Biên dịch mã nguồn |
| `mvn -q clean` | Xóa thư mục `target/` |
| `java -cp target/classes app.Main [d m y]` | Chạy app (CLI headless hoặc GUI) |

## Môi trường & Lưu ý

- Lab gốc dùng **NUnit (.NET)**; dự án dùng **JUnit (Java)** tương đương — **nêu rõ trong báo cáo** để tránh phản biện.
- Cần **mạng lần đầu** để Maven tải thư viện (JUnit/JaCoCo/PIT).
- Báo cáo nằm ở `target/site/jacoco/index.html` và `target/pit-reports/` — **không commit** `target/` (đã trong `.gitignore`).
- Mọi tài liệu (SRS, Test Plan, testcase, báo cáo) để trong `docs/`; đặt tên `SE113_<Loại>_<v?>.docx`.
