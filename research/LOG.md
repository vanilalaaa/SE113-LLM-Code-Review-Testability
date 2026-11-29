# Research log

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
- Lệnh 4: `python -I research/scripts/collect_baseline.py --commit "4c0af1f+eb0b5e5(uncommitted merge)"` → research/results/metrics.csv. Tổng per-class khớp PIT: total 99, killed 87.
- Lưu ý: đã sửa test_classes của WritingGradingService trong classes.csv (WritingGradingTest → WritingGradingServiceTest, tên file thật). Cột `loc` giữ nguyên, đếm lại bằng script thô ra 26/27/63/93/245 so với 27/28/65/94/248, chưa đối soát.
- Lưu ý: PIT chỉ nhắm 5 lớp này; "75% / 78%" lần trước không có report nào để đối chiếu (tài liệu Lab 4 ghi chưa có report PIT), nên không so sánh trực tiếp được.

## 2026-11-29 — commit merge
- Theo yêu cầu người dùng: commit merge eb0b5e5 trên research/baseline-lab4 → 2279a34 (chỉ file test, không có research/).
- `gradlew.bat build` → BUILD SUCCESSFUL (các task up-to-date sau lần test trước; 484 test pass, 0 lỗi). Không có lỗi cần sửa.
- Test làm đổi `docs/evaluation/rag/fixtures/question-bank-embeddings.csv` (tác dụng phụ khi chạy test); đã khôi phục bằng git checkout.

## 2026-11-29 — chạy lại trên develop (sau rebase)
- Review: nhánh tách sai gốc → đã `git rebase --onto origin/develop HEAD~1`; còn 1 commit (9 file trong research/). Bản cũ lưu ở nhánh `backup/research-baseline-lab4-old`. Chưa push. Các SHA 4c0af1f, eb0b5e5, 2279a34 trong log cũ không còn dùng; develop (2a4aba3) đã chứa sẵn đủ test của 5 lớp, không cần merge eb0b5e5.
- Commit đo: `2a4aba3` (origin/develop; mã nguồn backend không đổi so với khi đo, nhánh chỉ thêm research/). `metrics.csv` ghi SHA này, vì SHA commit research đổi theo rebase/amend.
- Lệnh: `gradlew.bat cleanTest build jacocoTestReport -I ../research/scripts/jacoco-xml.gradle.kts` → test CHẠY THẬT (`:test` executed), 557 test, 0 fail, 0 error, 1 skipped (research/results/gradle_build.log, gradle_test.log).
- Lệnh: `gradlew.bat pitest -I ../research/scripts/pitest.gradle.kts` → 99 mutation, killed 87, kết quả giống lần trước.
- PHẠM VI PIT (giữ nguyên cho các lần đo sau): targetClasses = 5 lớp; targetTests = com.pela.identity.domain.*, com.pela.identity.application.*, com.pela.rag.application.*, com.pela.writing.application.*; loại *IT, *IT$*, *ArchitectureTest, *EvaluationTest; threads=4, timeoutConstInMillis=10000, mockito -javaagent. Vì loại *IT nên điểm WritingGradingService có thể thấp hơn nếu IT cũng phủ lớp này (chưa đo thử).
- TIMED_OUT: log PIT có 1 cảnh báo "Minion exited abnormally due to TIMED_OUT"; 1 mutant TIMED_OUT, script tính vào killed (giống "detected" của PIT). Nếu không tính: killed=86/99 (86.9%), strength 86/92 (93.5%). Script nay in số TIMED_OUT/MEMORY_ERROR.
