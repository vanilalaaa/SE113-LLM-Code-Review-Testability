# @pela/fixtures

Test vector JSON dùng chung cho `packages/domain` (Vitest) và backend Java (JUnit).
Khoá JSON dùng `snake_case`. Khi đổi luật nghiệp vụ, sửa fixture trước rồi cho cả hai phía pass.

- `sm2-cases.json` — SM-2 (BR-26)
- `star-cases.json` — quy đổi Star (BR-16, BR-17, BR-18, BR-36): `starsForSession` và `starsToAward` (TS), `StarRating` (Java). Đây là bảng quy đổi tham chiếu mà PER-8 yêu cầu khớp 100%
- `word-count-cases.json` — đếm từ Writing (UC-10): `countWords` (TS) và `TextAnalysis.countWords` (Java)

`star-cases.json` chia theo bốn nhóm thay vì một mảng `cases` duy nhất, vì mỗi nhóm nạp cho một
hàm khác nhau: `accuracy_cases` (BR-16), `weekly_cases` (BR-17), `writing_cases` (BR-18, chỉ
backend vì bài Writing luôn do server chấm) và `replay_cases` (BR-36).
