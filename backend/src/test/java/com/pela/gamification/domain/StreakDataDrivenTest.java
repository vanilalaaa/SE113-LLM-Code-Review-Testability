package com.pela.gamification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/**
 * Data-driven test cho BR-11: bộ dữ liệu nằm ngoài code, trong
 * {@code src/test/resources/streak-cases.csv}.
 *
 * <p>Thêm một ca kiểm thử chỉ cần thêm một dòng CSV, không sửa Java. Hai cột {@code tc_id} và
 * {@code br} nối trực tiếp vào ma trận truy vết của Test Specification: khi test fail, thông báo
 * in ra ngay ID testcase và business rule bị vi phạm.
 *
 * <p>Ô {@code last_active_date} ghi {@code NONE} khi learner chưa học buổi nào — dùng chuỗi canh
 * thay vì ô rỗng để không phụ thuộc cách từng phiên bản JUnit đọc ô trống.
 */
class StreakDataDrivenTest {

    private static final String NO_DATE = "NONE";

    private final StreakPolicy policy = StreakPolicy.withDefaults();

    @ParameterizedTest(name = "{0} / {1} / nhánh {2} — {7}")
    @CsvFileSource(resources = "/streak-cases.csv", numLinesToSkip = 1)
    void streakRulesFromCsv(
            String tcId,
            String br,
            String nhanh,
            int currentStreak,
            String lastActiveDate,
            String today,
            int expectedStreak,
            String ghiChu) {

        StreakState state = StreakState.of(currentStreak, parseDate(lastActiveDate));

        StreakState after = policy.recordActivity(state, LocalDate.parse(today));

        assertThat(after.currentStreak())
                .as("%s (%s, nhánh %s): %s", tcId, br, nhanh, ghiChu)
                .isEqualTo(expectedStreak);
    }

    private static LocalDate parseDate(String raw) {
        return NO_DATE.equals(raw) ? null : LocalDate.parse(raw);
    }
}
