# Pull Request

## Mô tả
<!-- Thay đổi gì, vì sao. Link task/đầu việc nếu có. -->

## Loại thay đổi
- [ ] feat (chức năng)
- [ ] fix (sửa lỗi)
- [ ] test (thêm/sửa test)
- [ ] docs (tài liệu: SRS, Test Plan…)
- [ ] refactor / chore / ci

## Checklist (bắt buộc trước khi xin review)
- [ ] `mvn test` pass toàn bộ, build xanh, CI xanh
- [ ] Có test đi kèm (happy path + ≥2 ca biên/lỗi)
- [ ] Coverage không giảm dưới ngưỡng (branch ≥ 85% cho `app`)
- [ ] Đụng `core` → đã chạy mutation (PIT), không để mutant sống vô cớ
- [ ] GUI không chứa logic nghiệp vụ
- [ ] Không hardcode magic number; không nuốt exception
- [ ] Đã test trên bản build sạch (`mvn clean test`)

## Minh chứng
<!-- Ảnh báo cáo JaCoCo/PIT, hoặc log test. -->

## Reviewer
<!-- Tag ít nhất 1 người KHÔNG phải tác giả. -->
