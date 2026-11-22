package com.pela.gamification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
class StreakPolicyTest {

    private static final LocalDate D10 = LocalDate.of(2026, 11, 10);
    private final StreakPolicy policy = StreakPolicy.withDefaults();

    @Nested
    @DisplayName("recordActivity (BR-11)")
    class RecordActivity {

        @Test
        @DisplayName("TC-M2-001 / BR-11 / B1-T: học buổi đầu tiên thì streak = 1")
        void firstEverSessionStartsStreakAtOne() {
            StreakState after = policy.recordActivity(StreakState.NEW, D10);

            assertThat(after.currentStreak()).isEqualTo(1);
            assertThat(after.longestStreak()).isEqualTo(1);
            assertThat(after.lastActiveDate()).isEqualTo(D10);
        }

        @Test
        @DisplayName("TC-M2-002 / BR-11 / B2-T: học lần hai trong cùng ngày không cộng trùng")
        void secondSessionSameDayDoesNotIncrement() {
            StreakState state = StreakState.of(3, D10);

            StreakState after = policy.recordActivity(state, D10);

            assertThat(after).isSameAs(state);
        }

        @Test
        @DisplayName("TC-M2-003 / BR-11 / B3-T: học ngày kế tiếp thì streak + 1")
        void nextCalendarDayIncrements() {
            StreakState after = policy.recordActivity(StreakState.of(3, D10), D10.plusDays(1));

            assertThat(after.currentStreak()).isEqualTo(4);
            assertThat(after.longestStreak()).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-M2-004 / BR-11 / B3-F: lỡ đúng 1 ngày rồi học thì streak về 1")
        void oneMissedDayResetsToOne() {
            StreakState after = policy.recordActivity(StreakState.of(7, D10), D10.plusDays(2));

            assertThat(after.currentStreak()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-005 / BR-11 / B3-F: lỡ nhiều ngày rồi học thì streak về 1")
        void manyMissedDaysResetToOne() {
            StreakState after = policy.recordActivity(StreakState.of(7, D10), D10.plusDays(9));

            assertThat(after.currentStreak()).isEqualTo(1);
        }

        @Test
        @DisplayName("TC-M2-006 / BR-11: streak về 1 nhưng longestStreak được giữ")
        void resetKeepsLongestStreak() {
            StreakState state = new StreakState(7, 30, 0, null, null, null, D10);

            StreakState after = policy.recordActivity(state, D10.plusDays(5));

            assertThat(after.currentStreak()).isEqualTo(1);
            assertThat(after.longestStreak()).isEqualTo(30);
        }

        @Test
        @DisplayName("TC-M2-007 / BR-11 / B9-T: ngày truyền vào trước lastActiveDate thì báo lỗi")
        void dateBeforeLastActivityIsRejected() {
            assertThatThrownBy(() -> policy.recordActivity(StreakState.of(3, D10), D10.minusDays(1)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("lastActiveDate");
        }
    }

    @Nested
    @DisplayName("statusOn (Figure A-15)")
    class Status {

        @Test
        @DisplayName("TC-M2-010 / BR-11 / B4-T: chưa học buổi nào thì RESET")
        void neverStudiedIsReset() {
            assertThat(policy.statusOn(StreakState.NEW, D10)).isEqualTo(StreakStatus.RESET);
        }

        @Test
        @DisplayName("TC-M2-011 / BR-11 / B5-T: đã học hôm nay thì ACTIVE")
        void studiedTodayIsActive() {
            assertThat(policy.statusOn(StreakState.of(3, D10), D10)).isEqualTo(StreakStatus.ACTIVE);
        }

        @Test
        @DisplayName("TC-M2-012 / BR-11 / B5-T: học hôm qua, hôm nay chưa học thì vẫn ACTIVE")
        void studiedYesterdayIsStillActive() {
            assertThat(policy.statusOn(StreakState.of(3, D10), D10.plusDays(1)))
                    .isEqualTo(StreakStatus.ACTIVE);
        }

        @Test
        @DisplayName("TC-M2-013 / BR-27 / B6-T: lỡ đúng 1 ngày thì BROKEN")
        void exactlyOneMissedDayIsBroken() {
            assertThat(policy.statusOn(StreakState.of(3, D10), D10.plusDays(2)))
                    .isEqualTo(StreakStatus.BROKEN);
        }

        @Test
        @DisplayName("TC-M2-014 / BR-11 / B6-F: lỡ 2 ngày thì RESET")
        void twoMissedDaysIsReset() {
            assertThat(policy.statusOn(StreakState.of(3, D10), D10.plusDays(3)))
                    .isEqualTo(StreakStatus.RESET);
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
            assertThat(policy.canRestore(StreakState.of(5, D10), today)).isTrue();
        }

        @Test
        @DisplayName("TC-M2-021 / BR-27 / B7-F: còn ACTIVE thì không khôi phục")
        void activeStreakIsNotRestorable() {
            assertThat(policy.canRestore(StreakState.of(5, D10), D10.plusDays(1))).isFalse();
        }

        @Test
        @DisplayName("TC-M2-022 / BR-27 / B8-F: đã dùng hết 3 lượt trong tháng thì không khôi phục")
        void noRestoresLeftThisMonthIsNotRestorable() {
            StreakState state = new StreakState(5, 5, 3, firstOfMonth(today), null, null, D10);

            assertThat(policy.restoresLeft(state, today)).isZero();
            assertThat(policy.canRestore(state, today)).isFalse();
        }

        @Test
        @DisplayName("TC-M2-023 / BR-27: bộ đếm lượt reset sang tháng mới")
        void restoreCounterResetsOnTheFirstOfMonth() {
            StreakState state = new StreakState(5, 5, 3, LocalDate.of(2026, 10, 1), null, null, D10);

            assertThat(policy.restoresLeft(state, today)).isEqualTo(3);
            assertThat(policy.canRestore(state, today)).isTrue();
        }

        @Test
        @DisplayName("TC-M2-024 / BR-27: khôi phục đánh dấu ngày lỡ và chưa tăng streak")
        void restoreMarksMissedDayAndKeepsStreak() {
            StreakState after = policy.restore(StreakState.of(5, D10), today);

            assertThat(after.currentStreak()).isEqualTo(5);
            assertThat(after.lastActiveDate()).isEqualTo(D10.plusDays(1));
            assertThat(after.restoresUsed()).isEqualTo(1);
            assertThat(after.restoresMonth()).isEqualTo(firstOfMonth(today));
        }

        @Test
        @DisplayName("TC-M2-025 / BR-27: khôi phục rồi học hôm nay thì streak + 1")
        void activityAfterRestoreIncrementsStreak() {
            StreakState restored = policy.restore(StreakState.of(5, D10), today);

            StreakState after = policy.recordActivity(restored, today);

            assertThat(after.currentStreak()).isEqualTo(6);
        }

        @Test
        @DisplayName("TC-M2-026 / BR-27: lượt đã dùng trong tháng được cộng dồn")
        void restoreIncrementsExistingCounterWithinSameMonth() {
            StreakState state = new StreakState(5, 5, 1, firstOfMonth(today), null, null, D10);

            StreakState after = policy.restore(state, today);

            assertThat(after.restoresUsed()).isEqualTo(2);
        }

        @Test
        @DisplayName("TC-M2-027 / BR-27: khôi phục khi không đủ điều kiện thì báo lỗi")
        void restoringWhenNotRestorableThrows() {
            assertThatThrownBy(() -> policy.restore(StreakState.of(5, D10), D10.plusDays(5)))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("not restorable");
        }

        @Test
        @DisplayName("TC-M2-028 / BR-27: số lượt đã dùng vượt ngưỡng vẫn trả về 0, không âm")
        void restoresLeftNeverGoesNegative() {
            StreakPolicy stricter = new StreakPolicy(2);
            StreakState state = new StreakState(5, 5, 3, firstOfMonth(today), null, null, D10);

            assertThat(stricter.restoresLeft(state, today)).isZero();
        }

        private LocalDate firstOfMonth(LocalDate day) {
            return day.withDayOfMonth(1);
        }
    }

    @Nested
    @DisplayName("Ràng buộc dữ liệu")
    class Invariants {

        @Test
        @DisplayName("TC-M2-030: restoresPerMonth âm thì không tạo được policy")
        void negativeRestoresPerMonthIsRejected() {
            assertThatThrownBy(() -> new StreakPolicy(-1))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("TC-M2-031: restoresPerMonth = 0 là hợp lệ (tắt tính năng khôi phục)")
        void zeroRestoresPerMonthDisablesRestore() {
            StreakPolicy off = new StreakPolicy(0);

            assertThat(off.canRestore(StreakState.of(5, D10), D10.plusDays(2))).isFalse();
        }

        @Test
        @DisplayName("TC-M2-032: currentStreak âm thì không tạo được state")
        void negativeCurrentStreakIsRejected() {
            assertThatThrownBy(() -> new StreakState(-1, 0, 0, null, null, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("currentStreak");
        }

        @Test
        @DisplayName("TC-M2-033: longestStreak nhỏ hơn currentStreak thì không tạo được state")
        void longestSmallerThanCurrentIsRejected() {
            assertThatThrownBy(() -> new StreakState(5, 4, 0, null, null, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("longestStreak");
        }

        @Test
        @DisplayName("TC-M2-034: restoresUsed âm thì không tạo được state")
        void negativeRestoresUsedIsRejected() {
            assertThatThrownBy(() -> new StreakState(0, 0, -1, null, null, null, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("restoresUsed");
        }

        @Test
        @DisplayName("TC-M2-035: statusOn cũng từ chối ngày trước lastActiveDate")
        void statusOnRejectsDateBeforeLastActivity() {
            assertThatThrownBy(() -> policy.statusOn(StreakState.of(3, D10), D10.minusDays(1)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
