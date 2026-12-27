# Quy ước ánh xạ C1 lần trước (lớp gốc P01, P04, P05)

Nguồn: `research/llm/outputs/P01_C1_mapped.json`, `P04_C1_mapped.json`, `P05_C1_mapped.json` trên `origin/develop`
(`extracted_by: thinh`, `mapped_by: uyen`; LOG.md ghi ngày 2026-11-30). Tổng 25 thay đổi: P01 6, P04 7, P05 12.

## Cách ghi giá trị `smell` lần trước

- Lần trước ghi **tên nhóm** (`Complexity`, `Observability`), không ghi mã (`CPX-1`, `OBS-2`…).
- Thay đổi ngoài rubric ghi `"none"`. Lần trước không dùng `"OTHER"`.
- Không có thay đổi nào được gán `Controllability`.
- Kết quả: 10 thay đổi có nhóm (Complexity 5, Observability 5) và 15 thay đổi `none`.
- `line` là dòng trong file gốc; mỗi mục có thêm `method_line` (dòng khai báo method).
- Có mục gộp nhiều thay đổi nhỏ cùng chỗ thành một: P05-4 (zoneOf: hẹp catch + chặn null/rỗng + log khi fallback).
- Cách tách mục đợt 30/11: Thịnh tách lúc trích (LOG.md dòng 196: mỗi gạch đầu dòng của câu trả lời là một mục,
  gạch có 2 thay đổi thì tách đôi, ví dụ P04-1a tách helper / P04-1b đổi ternary thành if ở dòng 94); các file
  `_mapped.json` giữ nguyên change_id, line và summary của `_changes.json`, không tách thêm lúc ánh xạ. Khi đó
  không tách theo vị trí: P04-3a (requireNonNull ở constructor, embedForStorage, reembed) và P05-4 vẫn là một mục,
  nên khác quy tắc của bảng bản 2 (tách khi khác vị trí hoặc khác mục đích).

## Theo loại thay đổi

| Loại thay đổi | Mục lần trước (lớp-mã thay đổi: tóm tắt) | Giá trị đã gán |
|---|---|---|
| Null check (`Objects.requireNonNull`) | P01-1a: requireNonNull trên window, lockDuration trong compact constructor; P01-1c: kiểm tra null tham số onFailure(current, now); P04-3a: requireNonNull trong constructor, embedForStorage, reembed | none |
| Tách kiểm tra / thông báo lỗi cụ thể hơn | P01-1b: tách validation của constructor thành các kiểm tra riêng với thông báo lỗi riêng; P04-3b: thêm questionId vào thông báo lỗi not-found | none |
| Tách method / helper | P01-2a: tách điều kiện cửa sổ thời gian thành helper isWithinWindow; P04-1a: tách vòng lặp backfill thành processBatch và persistCandidateEmbedding; P05-6b: tách calculateWordLimit (min/max words) khỏi promptVariables; P05-6c: tách loadStarBands() khỏi saveResult | Complexity |
| Gom biến đếm vào lớp/đối tượng phụ | P04-2: thêm lớp lồng BackfillProgress giữ các bộ đếm | Complexity |
| Đổi ternary thành if | P04-1b: `activated += cond ? 1 : 0` → câu lệnh if | none |
| Đổi tên biến | P01-2b: failures → failureCount, windowOpen → withinWindow | none |
| Javadoc | P01-3: thêm Javadoc cho onFailure và onSuccess | none |
| Log: truyền exception vào log | P04-4a: truyền exception vào log.warn khi một candidate lỗi; P05-3a: log cả Throwable thay cho e.getClass().getSimpleName() | Observability |
| Log: thêm thông tin vào dòng log | P04-4b: thêm rateLimited vào log hoàn tất | Observability |
| Log: thêm log mới | P05-3b: thêm log cảnh báo trước lần thử lại | Observability |
| Bắt exception hẹp hơn + log khi fallback | P05-4: zoneOf bắt DateTimeException thay cho Exception, thêm chặn null/rỗng và log cảnh báo khi fallback (một mục) | Observability |
| Hằng số (tách literal thành hằng) | P05-5a: CLAIM_BUFFER (plusSeconds(60)); P05-5b: DEFAULT_CEFR_LEVEL, NO_PROMPT_TEXT, NONE_TEXT; P05-5c: DEFAULT_ZONE (Asia/Ho_Chi_Minh) | none |
| Đổi cấu trúc xử lý lỗi (luồng try-catch) | P05-1: chuyển phần việc sau claim vào trong try-catch để handleFailure luôn chạy; P05-2: thay due.forEach(this::gradeOne) bằng vòng lặp bắt lỗi từng bài | none |
| Viết lại stream / hiệu năng nhỏ | P05-6a: filter bằng Objects::nonNull và Predicate.not(String::isBlank); P05-6d: khởi tạo trước kích thước list kết quả | none |

## Loại thay đổi xuất hiện ở lớp cấy nhưng lần trước chưa có mục nào

Danh sách để người ánh xạ biết là chưa có quy ước; không phải gợi ý mã.

- Đổi tên lớp; đổi tên field; đổi tên method.
- Bỏ `new XxxAdapter()` trong lớp / inject qua constructor; thêm constructor dự phòng.
- Thay `System.out.println` bằng logger (hoặc bằng giá trị trả về).
- Xử lý `catch` rỗng (xoá try/catch, thêm log, ném lại).
- Thay `Instant.now()` bằng `clock.now()`; thêm overload nhận `Instant now`.
- Đổi phạm vi truy cập (`static final` → `private static final`, record → `public`).
- Xoá hoặc dịch comment / Javadoc; thêm comment đánh số bước.
- Thêm record DTO lồng; import thừa không dùng.
- Đổi null-check thành `Optional`; đảo điều kiện ternary.
- Đổi chữ trong thông báo log (không thêm hay bớt dữ liệu).
