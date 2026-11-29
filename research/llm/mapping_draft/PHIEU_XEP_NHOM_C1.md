# Kết quả ánh xạ tay 25 thay đổi của C1 (RQ1 — Bước 5, Người gán: Uyên)

Tổng cộng **25 thay đổi** (`P01`: 6, `P04`: 7, `P05`: 12):
- **`Complexity`**: **5 mục** (`P01-2a`, `P04-1a`, `P04-2`, `P05-6b`, `P05-6c`) — sau khi gộp trùng cấp method ở `P04.backfill` (`n_merged = 1`) còn **4 dự đoán cấp method**.
- **`Observability`**: **5 mục** (`P04-4a`, `P04-4b`, `P05-3a`, `P05-3b`, `P05-4`).
- **`Controllability`**: **0 mục**.
- **`none` (`UNMAPPED` — ngoài rubric testability)**: **15 mục** (`P01`: 5, `P04`: 3, `P05`: 7).

---

## Lớp `P01` — `LockoutPolicy` (6 mục)

| Mã | Method (`method_line`) | `line` | Tóm tắt thay đổi của C1 | Nhóm chọn |
| --- | --- | --- | --- | --- |
| `P01-1a` | `LockoutPolicy` (`12`) | `13` | Thêm `Objects.requireNonNull` cho `window` và `lockDuration` | `none` |
| `P01-1b` | `LockoutPolicy` (`12`) | `13` | Tách điều kiện kiểm tra trong constructor thành từng `if` riêng kèm message cụ thể | `none` |
| `P01-1c` | `onFailure` (`18`) | `18` | Thêm `Objects.requireNonNull` cho `current` và `now` ở đầu hàm | `none` |
| `P01-2a` | `onFailure` (`18`) | `22` | Tách biểu thức kiểm tra cửa sổ thời gian ra private helper `isWithinWindow` | `Complexity` |
| `P01-2b` | `onFailure` (`18`) | `22` | Đổi tên biến `failures -> failureCount`, `windowOpen -> withinWindow` | `none` |
| `P01-3` | `onFailure / onSuccess` (`18`) | `18` | Thêm chú thích Javadoc cho `onFailure` và `onSuccess` | `none` |

## Lớp `P04` — `PromptEmbeddingService` (7 mục)

| Mã | Method (`method_line`) | `line` | Tóm tắt thay đổi của C1 | Nhóm chọn |
| --- | --- | --- | --- | --- |
| `P04-1a` | `backfill` (`60`) | `60` | Tách vòng lặp `backfill` thành 2 private helper `processBatch` và `persistCandidateEmbedding` | `Complexity` |
| `P04-1b` | `backfill` (`60`) | `94` | Thay phép cộng toán tử 3 ngôi (`activated += cond ? 1 : 0`) bằng `if` tường minh | `none` |
| `P04-2` | `backfill` (`60`) | `60` | Tạo lớp lồng private `BackfillProgress` để gom các biến đếm trạng thái khả biến | `Complexity` |
| `P04-3a` | `PromptEmbeddingService` (`37`) | `37` | Thêm `Objects.requireNonNull` trong constructor và `embedForStorage`, `reembed` | `none` |
| `P04-3b` | `reembed` (`52`) | `54` | Nối thêm `questionId` vào chuỗi message của `NotFoundException` | `none` |
| `P04-4a` | `backfill` (`60`) | `90` | Truyền thêm ngoại lệ `e` vào cuối `log.warn(...)` để giữ stack trace | `Observability` |
| `P04-4b` | `backfill` (`60`) | `100` | Bổ sung trường `rateLimited={}` vào dòng `log.info` tổng kết cuối `backfill` | `Observability` |

## Lớp `P05` — `WritingGradingService` (12 mục)

| Mã | Method (`method_line`) | `line` | Tóm tắt thay đổi của C1 | Nhóm chọn |
| --- | --- | --- | --- | --- |
| `P05-1` | `gradeOne` (`106`) | `115` | Đưa phần việc sau khi `claim` vào khối `try-catch` để lỗi nào cũng chạy qua `handleFailure` | `none` |
| `P05-2` | `gradeDue` (`99`) | `101` | Thay `due.forEach(this::gradeOne)` bằng vòng `for` bọc `try-catch` và `log.error` | `none` |
| `P05-3a` | `gradeOne` (`106`) | `129` | Log toàn bộ `Throwable e` thay vì chỉ log `e.getClass().getSimpleName()` | `Observability` |
| `P05-3b` | `callWithOneRetry` (`136`) | `139` | Thêm dòng `log.warn(...)` trước khi gọi lại LLM lần thứ hai | `Observability` |
| `P05-4` | `zoneOf` (`270`) | `273` | Đổi `catch (Exception e)` thành `catch (DateTimeException e)`, thêm guard và `log.warn` | `Observability` |
| `P05-5a` | `gradeOne` (`106`) | `110` | Trích hằng số `CLAIM_BUFFER` thay cho `.plusSeconds(60)` | `none` |
| `P05-5b` | `promptVariables` (`163`) | `172` | Trích các hằng chuỗi `DEFAULT_CEFR_LEVEL`, `NO_PROMPT_TEXT`, `NONE_TEXT` | `none` |
| `P05-5c` | `zoneOf` (`270`) | `274` | Trích hằng `DEFAULT_ZONE` | `none` |
| `P05-6a` | `selectWords` (`234`) | `237` | Viết lại `.filter(...)` bằng `Objects::nonNull` và `Predicate.not(String::isBlank)` | `none` |
| `P05-6b` | `promptVariables` (`163`) | `167` | Tách helper `calculateWordLimit` để rút gọn `promptVariables` | `Complexity` |
| `P05-6c` | `saveResult` (`187`) | `208` | Tách helper `loadStarBands()` để rút gọn `saveResult` | `Complexity` |
| `P05-6d` | `selectWords` (`234`) | `253` | Cấp phát trước dung lượng `new ArrayList<>(selected.size())` | `none` |
