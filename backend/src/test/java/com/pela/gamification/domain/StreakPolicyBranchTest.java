package com.pela.gamification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pela.shared.domain.exception.ConflictException;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Statement & branch coverage cho {@link StreakPolicy} (M2 Streak & restore, BR-11 và BR-27).
 *
 * <p>Mỗi test phủ một cạnh trong control-flow graph. Mã nhánh B1…B9 khớp bảng nhánh trong
 * Test Specification, và {@code @DisplayName} mang theo ID testcase để truy vết từ SRS tới test.
 */
class StreakPolicyBranchTest {

    private static final LocalDate D10 = LocalDate.of(2026, 11, 10);
    /** Mặc định của system_setting {@code streak.restores_per_month}. */
    private static final int RESTORES_PER_MONTH = 3;

    private static StreakState streakOf(int current, LocalDate lastActiveDate) {
        return state(current, current, 0, null, lastActiveDate);
    }

    private static StreakState state(int current, int longest, int restoresUsed, LocalDate restoresMonth,
            LocalDate lastActiveDate) {
        return new StreakState(current, longest, lastActiveDate, restoresUsed, restoresMonth, null, null);
    }

    @Nested
    @DisplayName("recordActivity (BR-11)")
    class RecordActivity {

        @Test
        @DisplayName("TC-M2-001 / BR-11 / B1-T: học buổi đầu tiên thì streak = 1")
        void firstEverSessionStartsStreakAtOne() {
            StreakState after = StreakPolicy.recordActivity(StreakState.empty(), D10);

            assertThat(after.current()).isEqualTo(1);
            assertThat(after.longest()).isEqualTo(1);
            assertThat(after.lastActiveDate()).isEqualTo(D10);
        }

        @Test
        @DisplayName("TC-M2-002 / BR-11 / B2-T: học lần hai trong cùng ngày không cộng trùng")
        void secondSessionSameDayDoesNotIncrement() {
            StreakState state = streakOf(3, D10);

            StreakState after = StreakPolicy.recordActivity(state, D10);

            assertThat(after).isSameAs(state);
        }

        @Test
        @DisplayName("TC-M2-003 / BR-11 / B3-T: học ngày kế tiếp thì streak + 1")
        void nextCalendarDayIncrements() {
            StreakState after = StreakPolicy.recordActivity(streakOf(3, D10), D10.plusDays(1));

            assertThat(after.current()).isEqualTo(4);
            assertThat(after.longest()).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-M2-004 / BR-11 / B3-F: lỡ đúng 1 ngày rồi học thì streak về 1")
        void oneMissedDayResetsToOne() {
            StreakState after = StreakPolicy.recordActivity(streakOf(7, D10), D10.plusDays(2));

            assertThat(after.current()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-005 / BR-11 / B3-F: lỡ nhiều ngày rồi học thì streak về 1")
        void manyMissedDaysResetToOne() {
            StreakState after = StreakPolicy.recordActivity(streakOf(7, D10), D10.plusDays(9));

            assertThat(after.current()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-006 / BR-11: streak về 1 nhưng longestStreak được giữ")
        void resetKeepsLongestStreak() {
            StreakState state = state(7, 30, 0, null, D10);

            StreakState after = StreakPolicy.recordActivity(state, D10.plusDays(5));

            assertThat(after.current()).isEqualTo(1);
            assertThat(after.longest()).isEqualTo(30);
        }

        @Test
        @DisplayName("TC-M2-007 / BR-11 / B9-T: ngày trước lastActiveDate (dữ liệu tạo bù) không đổi chuỗi")
        void dateBeforeLastActivityKeepsState() {
            StreakState state = streakOf(3, D10);

            assertThat(StreakPolicy.recordActivity(state, D10.minusDays(1))).isSameAs(state);
        }
    }

    @Nested
    @DisplayName("currentAt và restorableDay (Figure A-15)")
    class Status {

        @Test
        @DisplayName("TC-M2-010 / BR-11 / B4-T: chưa học buổi nào thì streak hiển thị 0, không có ngày khôi phục")
        void neverStudiedIsReset() {
            assertThat(StreakPolicy.currentAt(StreakState.empty(), D10)).isZero();
            assertThat(StreakPolicy.restorableDay(StreakState.empty(), D10)).isNull();
        }

        @Test
        @DisplayName("TC-M2-011 / BR-11 / B5-T: đã học hôm nay thì giữ chuỗi")
        void studiedTodayIsActive() {
            assertThat(StreakPolicy.currentAt(streakOf(3, D10), D10)).isEqualTo(3);
        }

        @Test
        @DisplayName("TC-M2-012 / BR-11 / B5-T: học hôm qua, hôm nay chưa học thì vẫn giữ chuỗi")
        void studiedYesterdayIsStillActive() {
            assertThat(StreakPolicy.currentAt(streakOf(3, D10), D10.plusDays(1))).isEqualTo(3);
        }

        @Test
        @DisplayName("TC-M2-013 / BR-27 / B6-T: lỡ đúng 1 ngày thì hiển thị 0 nhưng khôi phục được ngày lỡ")
        void exactlyOneMissedDayIsBroken() {
            LocalDate today = D10.plusDays(2);

            assertThat(StreakPolicy.currentAt(streakOf(3, D10), today)).isZero();
            assertThat(StreakPolicy.restorableDay(streakOf(3, D10), today)).isEqualTo(D10.plusDays(1));
        }

        @Test
        @DisplayName("TC-M2-014 / BR-11 / B6-F: lỡ 2 ngày thì mất chuỗi, không khôi phục được")
        void twoMissedDaysIsReset() {
            LocalDate today = D10.plusDays(3);

            assertThat(StreakPolicy.currentAt(streakOf(3, D10), today)).isZero();
            assertThat(StreakPolicy.restorableDay(streakOf(3, D10), today)).isNull();
        }
    }

    @Nested
    @DisplayName("restore (BR-27)")
    class Restore {

        /** Lỡ ngày 11, hôm nay là 12 — đúng cửa sổ khôi phục. */
        private final LocalDate today = D10.plusDays(2);

        @Test
        @DisplayName("TC-M2-020 / BR-27 / B7-T: lỡ 1 ngày và còn lượt thì khôi phục được")
        void brokenWithRestoresLeftIsRestorable() {
            assertThat(StreakPolicy.restorableDay(streakOf(5, D10), today)).isEqualTo(D10.plusDays(1));
            assertThat(StreakPolicy.restore(streakOf(5, D10), today, RESTORES_PER_MONTH).restoresUsed()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-021 / BR-27 / B7-F: chuỗi chưa đứt thì không khôi phục")
        void activeStreakIsNotRestorable() {
            assertThat(StreakPolicy.restorableDay(streakOf(5, D10), D10.plusDays(1))).isNull();
        }

        @Test
        @DisplayName("TC-M2-022 / BR-27 / B8-F: đã dùng hết 3 lượt trong tháng thì không khôi phục")
        void noRestoresLeftThisMonthIsNotRestorable() {
            StreakState state = state(5, 5, 3, firstOfMonth(today), D10);

            assertThat(StreakPolicy.restoresUsedIn(state, today)).isEqualTo(3);
            assertRejected(state, today, RESTORES_PER_MONTH, StreakPolicy.RESTORE_LIMIT_REACHED);
        }

        @Test
        @DisplayName("TC-M2-023 / BR-27: bộ đếm lượt reset sang tháng mới")
        void restoreCounterResetsOnTheFirstOfMonth() {
            StreakState state = state(5, 5, 3, LocalDate.of(2026, 10, 1), D10);

            assertThat(StreakPolicy.restoresUsedIn(state, today)).isZero();
            assertThat(StreakPolicy.restore(state, today, RESTORES_PER_MONTH).restoresUsed()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-024 / BR-27: khôi phục đánh dấu ngày lỡ và chưa tăng streak")
        void restoreMarksMissedDayAndKeepsStreak() {
            StreakState after = StreakPolicy.restore(streakOf(5, D10), today, RESTORES_PER_MONTH);

            assertThat(after.current()).isEqualTo(5);
            assertThat(after.lastActiveDate()).isEqualTo(D10.plusDays(1));
            assertThat(after.restoresUsed()).isEqualTo(1);
            assertThat(after.restoresMonth()).isEqualTo(firstOfMonth(today));
        }

        @Test
        @DisplayName("TC-M2-025 / BR-27: khôi phục rồi học hôm nay thì streak + 1")
        void activityAfterRestoreIncrementsStreak() {
            StreakState restored = StreakPolicy.restore(streakOf(5, D10), today, RESTORES_PER_MONTH);

            StreakState after = StreakPolicy.recordActivity(restored, today);

            assertThat(after.current()).isEqualTo(6);
        }

        @Test
        @DisplayName("TC-M2-026 / BR-27: lượt đã dùng trong tháng được cộng dồn")
        void restoreIncrementsExistingCounterWithinSameMonth() {
            StreakState state = state(5, 5, 1, firstOfMonth(today), D10);

            StreakState after = StreakPolicy.restore(state, today, RESTORES_PER_MONTH);

            assertThat(after.restoresUsed()).isEqualTo(2);
        }

        @Test
        @DisplayName("TC-M2-027 / BR-27: khôi phục khi không đủ điều kiện thì báo lỗi")
        void restoringWhenNotRestorableThrows() {
            assertRejected(streakOf(5, D10), D10.plusDays(5), RESTORES_PER_MONTH, StreakPolicy.RESTORE_NOT_AVAILABLE);
        }

        @Test
        @DisplayName("TC-M2-028 / BR-27: số lượt đã dùng vượt ngưỡng vẫn bị từ chối")
        void usedAboveLimitIsStillRejected() {
            assertRejected(state(5, 5, 3, firstOfMonth(today), D10), today, 2, StreakPolicy.RESTORE_LIMIT_REACHED);
        }

        @Test
        @DisplayName("TC-M2-031: restoresPerMonth = 0 tắt tính năng khôi phục")
        void zeroRestoresPerMonthDisablesRestore() {
            assertRejected(streakOf(5, D10), today, 0, StreakPolicy.RESTORE_LIMIT_REACHED);
        }

        private static void assertRejected(StreakState state, LocalDate day, int limit, String code) {
            assertThatThrownBy(() -> StreakPolicy.restore(state, day, limit))
                    .isInstanceOf(ConflictException.class)
                    .extracting("code").isEqualTo(code);
        }

        private LocalDate firstOfMonth(LocalDate day) {
            return day.withDayOfMonth(1);
        }
    }
}
