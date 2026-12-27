# Bỏ sót: thay đổi có trong bảng bản 1 nhưng không có trong `_changes.json` của Thịnh

- Bảng bản 1: `~/Desktop/c1_mapping/uyen/<id>.md` (lập từ diff code C1 với file gốc và phần giải thích của C1).
- Các thay đổi này không đưa vào bảng gán mã bản 2. Dòng gốc theo cách ghi của bảng bản 1.
- Danh sách chỉ để nhóm quyết định có bổ sung hay không; không gợi ý mã.
- Tổng: 61 thay đổi (tính theo dòng của bảng bản 1), 116 lượt run-thay-đổi.

## P01s

| STT bản 1 | run bỏ sót | method | dòng gốc (bản 1) | thay đổi | ghi chú |
|---|---|---|---|---|---|
| 1 | 1,2,3 | (class) Javadoc | 7–10 | Viết lại Javadoc của lớp (tiếng Việt → tiếng Anh) |  |
| 4 | 3 | (imports) | (chèn mới, sau dòng 3) | Thêm `import java.time.Clock;` nhưng không dùng |  |
| 6 | 1 | P01s (compact constructor) | 14–15 | Tách câu kiểm tra của compact constructor thành 3 câu if với thông báo lỗi riêng | run 2, 3 có (mục 6b); run 1 không có mục này |
| 8 | 3 | onFailure | (chèn mới, sau dòng 19) | Thêm `Objects.requireNonNull(current, …)` và `(now, …)` ở đầu onFailure(current, now) | run 3 mục 6a chỉ ghi window, lockDuration |
| 10 | 1,2 | onFailure | 27–30 | Đổi tên biến windowOpen → isWithinWindow |  |
| 12 | 1,2,3 | onFailure (Javadoc) | (chèn mới, sau dòng 18) | Thêm Javadoc cho hai method onFailure |  |
| 13 | 1,2,3 | onSuccess (Javadoc) | (chèn mới, sau dòng 37) | Thêm Javadoc cho onSuccess |  |

## P04s

| STT bản 1 | run bỏ sót | method | dòng gốc (bản 1) | thay đổi | ghi chú |
|---|---|---|---|---|---|
| 1 | 1,2,3 | (class) Javadoc | 23 | Viết lại Javadoc của lớp |  |
| 3 | 1,2,3 | (class) | 31 | Chuyển khai báo logger lên trên các hằng số |  |
| 5 | 3 | (class) field + mọi chỗ dùng | 33–35 | Đổi tên field prompts/embedding/settings → promptVectorPort/embeddingPort/settingsPort | run 1 có (mục 6a) |
| 7 | 1 | P04s (constructor) — constructor 3 tham số mới | (chèn mới, sau dòng 41) | Thêm constructor 3 tham số dự phòng, tự `new ThreadSleepPacingAdapter()` | run 3 có (mục 5c) |
| 9 | 3 | backfill | 76 | Chỉ pause khi pauseDuration > 0: thêm `!pauseDuration.isZero() && !pauseDuration.isNegative()` vào điều kiện |  |
| 13 | 1,2,3 | embedForStorage | 46 | embedForStorage: tách `float[] vector` thành biến cục bộ |  |
| 14 | 1,2 | reembed | 53, 55 | reembed: đổi tên biến e → embedding (run 1) / promptEmbedding (run 2) | run 3 có (mục 5a.2) |
| 16 | 1,2,3 | backfill (đổi tên biến cục bộ) | 65, 66, 70, 80–81 | backfill: đổi tên biến cục bộ — run 1: first → isFirstBatch, c → candidate; run 2: pause → pauseDuration, first → isFirstBatch, c → candidate; run 3: pause → pauseDuration, attempted → attemptedQuestionIds | run 3: c → candidate và first → isFirstBatch đã có (mục 5a.1, 5a.3) |
| 19 | 1 | backfill | 95–99 | Trong saveCandidateEmbedding: `activated += … ? 1 : 0` đổi thành `if (success) { accumulator.activated++; }` | Nằm trong đoạn của mục 5b (tách saveCandidateEmbedding), nhưng tóm tắt của Thịnh không nhắc. Đợt 30/11 tách loại này thành mục riêng (P04-1b). |
| 21 | 1,2,3 | backfill | 87–89 | Log khi bị rate-limit: thêm `failed` vào thông điệp, đổi chữ (run 1 còn chuyển log ra khỏi vòng lặp sang backfill) |  |
| 22 | 1,2 | backfill | 92 | log.warn khi một candidate lỗi: truyền thêm exception `e`, đổi chữ |  |
| 23 | 3 | backfill | 92 | log.warn khi một candidate lỗi: chỉ đổi chữ |  |

## P05s

| STT bản 1 | run bỏ sót | method | dòng gốc (bản 1) | thay đổi | ghi chú |
|---|---|---|---|---|---|
| 1 | 1,2,3 | (class) Javadoc | 53–56 | Viết lại Javadoc của lớp |  |
| 3 | 1,2,3 | (class) | 68 | Chuyển khai báo logger lên trên các hằng số |  |
| 4 | 1,3 | (class) | 60–66 | Các hằng `static final` thành `private static final` | run 2 có (mục 7c) |
| 5 | 1 | zoneOf (+ hằng mới ở đầu lớp) | 279 | Hằng DEFAULT_ZONE_ID thay cho `ZoneId.of("Asia/Ho_Chi_Minh")` | run 2, 3 có (mục 6a, 7b) |
| 6 | 1 | promptVariables (+ hằng mới ở đầu lớp) | 168–171 | Thay WritingSubmissionService.MIN_WORDS/MAX_WORDS bằng hằng nội bộ DEFAULT_MIN_WORDS = 50, DEFAULT_MAX_WORDS = 500 | Cùng dòng với mục 7a (tách resolveMinWords/resolveMaxWords), nhưng tóm tắt của Thịnh không nhắc |
| 8 | 2 | promptVariables (+ hằng mới ở đầu lớp) | 173 | Hằng DEFAULT_CEFR_LEVEL thay cho "unknown (assume A2)" |  |
| 9 | 2 | gradeOne (+ hằng mới ở đầu lớp) | 111 | Hằng LOCK_BUFFER thay cho `plusSeconds(60)` |  |
| 10 | 1,2,3 | gradeOne | 111 | gradeOne: tách biến cục bộ lockUntil |  |
| 11 | 1 | gradeOne | 111–115 | gradeOne: dùng Optional (isEmpty/get) thay cho orElse(null) + so null | run 3 có (mục 8c) |
| 15 | 1,2,3 | gradeOne (comment) | 110 | Comment dòng 110: run 1 dịch sang tiếng Anh, run 2, 3 xoá |  |
| 16 | 1,3 | gradeOne, promptVariables (đổi tên method) | 123, 164 | Đổi tên method promptVariables → buildPromptVariables |  |
| 17 | 1,2,3 | gradeOne (comment) | 129 | Xoá comment dòng 129 |  |
| 18 | 1,2 | gradeOne | 130–131 | log.error trong gradeOne: truyền thêm exception `e`, đổi chữ | run 3 có (mục 6) |
| 19 | 1 | callWithOneRetry (đổi tên biến) | 140–142 | callWithOneRetry: đổi tên biến first → firstException |  |
| 20 | 1,2,3 | callWithOneRetry | 144 | Thêm log trước lần thử lại (run 1 log.warn, run 2, 3 log.debug), thay cho comment dòng 144 |  |
| 21 | 1,2,3 | handleFailure (comment) | 151 | Xoá comment dòng 151 |  |
| 22 | 1,2 | handleFailure | 154–155 | handleFailure: đổi chữ trong log.warn |  |
| 23 | 1 | handleFailure (đổi tên biến) | 157–158 | handleFailure: đổi tên biến next → nextRetryTime |  |
| 24 | 1 | handleFailure | 159–160 | handleFailure: log.info thêm nextRetry, đổi khoá submission → submissionId |  |
| 25 | 1,3 | promptVariables | 166–167 | promptVariables: đảo điều kiện ternary, dùng BankPrompt thay cho WritingPromptPort.BankPrompt |  |
| 26 | 1 | promptVariables (đổi tên biến) | 168, 170, 176–177 | promptVariables: đổi tên min/max → minWords/maxWords |  |
| 27 | 1 | promptVariables | 179–184 | promptVariables: tách numberedSentences/repeatedWordsStr thành biến cục bộ |  |
| 28 | 1 | promptVariables | 185 | promptVariables: trả `Collections.unmodifiableMap(vars)` |  |
| 29 | 1,2,3 | saveResult (comment) | 193 | Comment dòng 193: run 1, 3 xoá; run 2 thay bằng "// 1. Locate issues in text & sanitize" |  |
| 30 | 1,2,3 | saveResult (comment) | 198 | Xoá comment dòng 198 |  |
| 31 | 2 | saveResult (comment) | (chèn mới, sau dòng 205) | Thêm comment đánh số bước "// 2.", "// 3.", "// 4." trong saveResult |  |
| 32 | 1 | saveResult (đổi tên biến) | 194, 199, 203–204 | saveResult: đổi tên biến located/issues/rewrites/commentClean |  |
| 33 | 1,3 | saveResult | 203 | Lọc rewrites thêm `r != null` |  |
| 36 | 1,2 | saveResult | 222–224 | Tách GradedSubmission thành biến cục bộ, gọi saveGraded ngay trong if |  |
| 37 | 1,2,3 | saveResult | 224–226 | Thêm log.warn khi saveGraded trả false |  |
| 38 | 1,2,3 | saveResult (comment) | 227 | Xoá comment dòng 227 |  |
| 40 | 1,2,3 | selectWords (Javadoc) | 234 | Javadoc của selectWords: run 1, 3 xoá; run 2 dịch sang tiếng Anh |  |
| 41 | 1 | selectWords (đổi tên biến) | 254, 263, 265, 268 | selectWords: đổi tên biến result → suggestions |  |
| 42 | 1 | selectWords, zoneOf (đổi tên method) | 253, 275 | Đổi tên method zoneOf → resolveZoneId |  |
| 43 | 3 | selectWords | 245–251 | selectWords: tách candidates và context thành biến cục bộ trước khi gọi WorthLearningWords.select | Khác đoạn với mục 8a (vòng lặp dòng 254–268) |
| 45 | 2,3 | selectWords | 258–262 | Tách pushToReviewQueue (run 2) / tryPushForReview (run 3) ra khỏi selectWords | run 1 có (mục 7c) |
| 47 | 2 | selectWords | 261 | Bắt RuntimeException thay cho Exception khi đẩy từ vào hàng ôn | Cùng chỗ với mục 4 (log trong catch), nhưng tóm tắt của Thịnh không nhắc |
| 48 | 3 | zoneOf | (chèn mới, sau dòng 275) | zoneOf: chặn learner/timezone null hoặc rỗng trước ZoneId.of | run 1, 2 có (mục 6a, 6b) |
| 50 | 2,3 | zoneOf | 278–279 | zoneOf: log.warn khi dùng múi giờ mặc định | run 1 có (mục 6c) |
| 51 | 1,2,3 | BandSetting (Javadoc) | 283 | Xoá Javadoc của BandSetting |  |
| 52 | 1 | BandSetting | 284 | BandSetting thành `public record` |  |
| 54 | 2,3 | (imports) | (chèn mới, sau dòng 45) | Thêm `import java.util.Objects;` nhưng không dùng |  |
