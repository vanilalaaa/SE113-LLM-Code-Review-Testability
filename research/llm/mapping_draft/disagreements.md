# Bất đồng gán mã C1 trên lớp cấy (Uyên – Văn)

- Bài so: `research/llm/mapping_draft/uyen/<id>.md` (Uyên) và `research/llm/mapping_draft/van/<id>.md` trên `feature/van-c1-mapping` ce6216e (Văn, PR #27).
- Đồng thuận theo mã: 40/44; theo nhóm (Controllability, Observability, Complexity, none): 43/44.
  P01s: mã 8/8, nhóm 8/8; P04s: mã 17/17, nhóm 17/17; P05s: mã 15/19, nhóm 18/19.
- Dòng khác mã nhưng cùng nhóm: P05s STT 7, P05s STT 8, P05s STT 17.
- Dòng khác nhóm: P05s STT 15.
- Hai cột cuối để người chốt điền.

| lớp | STT | dòng gốc | code trước | code sau | mã Uyên | mã Văn | ghi chú Uyên | ghi chú Văn | mã chốt | lý do chốt |
|---|---|---|---|---|---|---|---|---|---|---|
| P05s | 7 | 278 | `} catch (Exception e) {` | **run 1:**<br>`} catch (DateTimeException e) {`<br><br>**run 2:**<br>`} catch (DateTimeException e) {`<br><br>**run 3:**<br>`} catch (ZoneRulesException \| IllegalArgumentException e) {` | OBS | OBS-2 | — | Thu hẹp `catch (Exception e)` trong `zoneOf` thành ngoại lệ cụ thể (`DateTimeException` / `ZoneRulesException \| IllegalArgumentException`) để không che giấu lỗi khác (theo quy ước P05-4) | OBS | catch ở zoneOf trả về giá trị mặc định, không phải nuốt lỗi như OBS-2. |
| P05s | 8 | 279<br>(Thịnh ghi run 1: 278) | `} catch (Exception e) {`<br>`    return ZoneId.of("Asia/Ho_Chi_Minh");` | **run 1:**<br>`log.warn("Invalid timezone '{}' for learner {}, falling back to default.", learner.timezone(), learner.id());` | OBS | OBS-2 | — | Thêm `log.warn` khi `zoneOf` rơi vào nhánh catch dùng múi giờ mặc định (theo quy ước P05-4) | OBS | chỉ thêm log, không xử lý catch rỗng. |
| P05s | 15 | 164 | `private Map<String, String> promptVariables(Claimed claimed, UserAccount learner, List<Sentence> sentences,`<br>`        List<RepeatedWord> repeated) {` | **run 2:**<br>(không thấy thay đổi code tương ứng ở run 2: promptVariables chỉ được xuống dòng lại, không có helper mới) | none | CPX-1 | lời giải thích nêu tách helper nhưng code thực tế không tách hàm mới, chỉ xuống dòng lại | C1 tóm tắt là tách xây dựng biến prompt thành helper (giảm độ phức tạp `promptVariables`), dù trong code run 2 thực tế chỉ xuống dòng lại mà chưa tách method mới | none | code run 2 không có thay đổi tương ứng; quy tắc đã chốt trước khi gán là chỉ tính khi code thật sự đổi. |
| P05s | 17 | 130 | `log.error("Writing grading error: submission={}, {}", claimed.submissionId(), e.getClass().getSimpleName());`<br>`handleFailure(claimed, new AiCallException(AiCallException.Kind.UPSTREAM_ERROR, "grading error", e));` | **run 3:**<br>`log.error("Writing grading error: submission={}", claimed.submissionId(), e);`<br>`handleFailure(claimed, new AiCallException(AiCallException.Kind.UPSTREAM_ERROR, "grading error", e));` | OBS | OBS-2 | — | Truyền thêm đối tượng ngoại lệ `e` vào `log.error` trong `gradeOne` để giữ stack trace (theo quy ước P04-4a, P05-3a) | OBS | chỗ này đã có log và xử lý lỗi, C1 chỉ thêm stack trace. |
