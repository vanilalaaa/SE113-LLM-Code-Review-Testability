# Báo cáo lỗi Wave 2 gửi nhóm PELA

- **Người báo:** Huynh Tinh Van
- **Ngày chạy test:** 26/12/2026, repo QA, commit test `25bf4004`
- **Đối chiếu code PELA:** nhánh `develop`, commit `61a1fbc0`; các file dẫn dưới đây của service RAG, Hồ sơ và Cài đặt giống bản đã test
- **Môi trường:** JUnit + Testcontainers (PostgreSQL, pgvector). LLM và embedding là stub. Chưa thử trên thiết bị hay server đang deploy.

| Mã | Tóm tắt | Loại | Mức đề xuất | Cần PELA |
|---|---|---|---|---|
| DEF-W2-01 | App không cho sửa câu trả lời khảo sát sau onboarding | Thiếu chức năng so với SRS | Trung bình | Bổ sung màn hình, hoặc sửa SRS |
| DEF-W2-02 | Nhật ký không phân biệt đề gần trùng với output sai khác | Thiếu chi tiết trong nhật ký | Thấp | Quyết định có tách lý do không |
| DEF-W2-03 | Đề dự phòng không tính vào hạn mức 10 lượt/ngày | SRS chưa rõ | Chưa xếp, chờ trả lời | Chốt cách đếm |

## DEF-W2-01: App không cho sửa câu trả lời khảo sát sau onboarding

- **Yêu cầu:** SRS `Onboarding.Profile.Store`: câu trả lời khảo sát phải "be editable later".
- **Test case:** TC-ONB-12

**Các bước**
1. Hoàn thành onboarding, chọn thời gian học 10 phút/ngày.
2. Mở Hồ sơ, Chỉnh sửa hồ sơ, rồi Cài đặt.
3. Tìm chỗ đổi thời gian học thành 20 phút.

**Mong đợi:** đổi được, và Daily Challenge kế tiếp theo thời gian học mới.

**Thực tế:** không có chỗ nào để đổi. Màn khảo sát chỉ nằm trong luồng onboarding.

**Bằng chứng** (đọc code, chưa bấm thử trên thiết bị)
- `frontend/apps/mobile/src/app/navigation/OnboardingNavigator.tsx:24`: nơi duy nhất đăng ký màn `Survey`.
- `frontend/apps/mobile/src/features/settings/presentation/SettingsScreen.tsx:18-30`: danh sách mục Cài đặt không có khảo sát hay thời gian học.
- Phía server đã chạy đúng: `OnboardingWave2IT.editedStudyTimeChangesTheNextDailyChallengeSize` gửi lại `POST /v1/onboarding/survey` từ 10 lên 20 phút, Daily Challenge hôm sau tăng từ 12 lên 15 câu.

**Ảnh hưởng:** người học chọn nhầm hoặc đổi nhu cầu thì không chỉnh được số câu Daily Challenge và chủ đề yêu thích dùng để tạo đề Writing.

**Gợi ý:** thêm mục "Mục tiêu học tập" trong Hồ sơ hoặc Cài đặt, dùng lại API có sẵn. API này giữ cấp định hướng của lần khảo sát đầu (`SurveyService.java:62`), nên màn sửa cần nói rõ là không đổi trình độ.

## DEF-W2-02: Nhật ký không phân biệt đề gần trùng với output sai khác

- **Yêu cầu:** SRS `RAG.Generate.Validate`, `RAG.Fallback.Record`, `PELA-RPT-2` (tỉ lệ dự phòng "by fallback reason")
- **Test case:** TC-RAG-08

**Các bước**
1. Cho LLM trả một đề có độ giống 0.95 so với một đề trong kho cùng chủ đề và trình độ.
2. Xem `reason` của dòng mới trong `rag_generation_log`.

**Mong đợi:** có lý do riêng cho đề gần trùng. Test case gọi là `near_copy`.

**Thực tế:** `reason = INVALID_OUTPUT`, giống trường hợp đề sai dạng bài hoặc sai số từ.

**Phần đang đúng:** đề ở 0.95 bị loại và người học nhận đề kho; đề ở 0.949 được nhận.

**Bằng chứng**
- `GenerateWritingPromptService.java:170` và `:181`: hai nguyên nhân khác nhau cùng ném `INVALID_OUTPUT`.
- `RagWave2IT.nearCopyOfABankPromptIsRejectedAtTheLimit`: test này ghi lại hành vi hiện tại, nên đang Pass dù test case Fail.

**Lưu ý:** có vẻ đây là chủ ý, vì chú thích của `FallbackReason.INVALID_OUTPUT` ghi rõ gồm cả "quá giống đề kho". SRS không quy định tên lý do. Báo cáo PELA-RPT-2 đầy đủ cũng nằm ngoài Release 1.0.

**Ảnh hưởng:** không ảnh hưởng người học. Nhóm không đo được AI chép đề kho bao nhiêu lần, nên khó chỉnh ngưỡng 0.95 hay prompt.

**Gợi ý:** thêm `NEAR_COPY` vào `FallbackReason` và một migration mới mở rộng `rag_generation_log_reason_check`. Nếu giữ như hiện tại, báo lại để sửa mong đợi của TC-RAG-08.

## DEF-W2-03: Đề dự phòng không tính vào hạn mức 10 lượt/ngày

- **Yêu cầu:** SRS `RAG.Limit.Daily`: "A learner may request at most 10 AI-generated prompts per day".
- **Test case:** TC-RAG-13, theo giả định Q7 trong Test Spec 3.5.2

**Các bước**
1. Cho LLM trả JSON sai và yêu cầu đề AI 10 lần. Cả 10 lần đều nhận đề kho.
2. Cho LLM hoạt động lại và yêu cầu lần thứ 11 trong cùng ngày.

**Mong đợi theo giả định Q7:** lần 11 nhận đề kho, vì mọi yêu cầu đều tính lượt.

**Thực tế:** lần 11 vẫn được AI tạo đề. Chỉ đề AI đã phát mới tính lượt, gồm cả đề lấy từ cache.

**Phần đang đúng:** sau 10 đề AI đã phát, lần 11 nhận đề kho với lý do `DAILY_LIMIT`.

**Bằng chứng**
- `GenerateWritingPromptService.java:125-133`: chú thích ghi "đề dự phòng từ kho không tính", nên đây là chủ ý.
- `JdbcPromptCacheAdapter.java:96-101`: đếm theo bảng `rag_cache_serve`.
- `RagWave2IT.fallbacksDoNotUseUpTheDailyLimit`: test này ghi lại hành vi hiện tại, nên đang Pass.

**Lưu ý:** SRS không nói đề dự phòng có tính lượt hay không. Code hiện tại vẫn hợp với cách đọc "đề do AI tạo", nên đây là câu hỏi, chưa phải lỗi chắc chắn.

**Ảnh hưởng:** khi AI trả kết quả hỏng liên tục, người học không mất lượt, nhưng mỗi lần thử vẫn gọi Gemini và hạn mức này không chặn chi phí đó.

**Câu hỏi cho PELA:** đề dự phòng có tính vào 10 lượt không?
- **Không tính (đề xuất):** giữ code, ghi rõ vào SRS, nhóm QA sửa mong đợi của TC-RAG-13 rồi chạy lại. Người học không mất lượt vì lỗi của hệ thống.
- **Có tính:** cần sửa cách đếm trong code.

## Phản hồi

| Mã | Quyết định của PELA | Người trả lời | Ngày |
|---|---|---|---|
| DEF-W2-01 | | | |
| DEF-W2-02 | | | |
| DEF-W2-03 | | | |
