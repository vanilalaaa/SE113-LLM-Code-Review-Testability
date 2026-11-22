package com.pela.gamification.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.gamification.domain.StreakPolicy;
import com.pela.gamification.domain.StreakState;
import com.pela.gamification.domain.StreakStatus;
import com.pela.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link StreakService} với đồng hồ cố định: thời gian đi qua {@code ClockPort} nên test không
 * phải chờ ngày thật trôi qua.
 *
 * <p>Nhóm test cuối kiểm đúng chỗ dễ sai nhất của BR-11: ranh giới "trước 00:00 giờ địa phương"
 * được tính theo múi giờ của learner, không theo UTC.
 */
class StreakServiceTest {

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");

    /** 2026-11-10 08:00 giờ VN. */
    private static final Instant MORNING_10_NOV = Instant.parse("2026-11-10T01:00:00Z");

    @Test
    @DisplayName("TC-M2-050 / BR-11: học buổi đầu tiên thì streak = 1 theo ngày local")
    void firstSessionUsesLocalDate() {
        MutableClock clock = new MutableClock(MORNING_10_NOV);
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());

        StreakState after = service.onLearningSessionCompleted(StreakState.NEW, VN);

        assertThat(after.currentStreak()).isEqualTo(1);
        assertThat(after.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 10));
    }

    @Test
    @DisplayName("TC-M2-051 / BR-11: tua đồng hồ sang ngày kế tiếp thì streak + 1")
    void advancingOneDayIncrementsStreak() {
        MutableClock clock = new MutableClock(MORNING_10_NOV);
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());
        StreakState state = service.onLearningSessionCompleted(StreakState.NEW, VN);

        clock.advance(Duration.ofDays(1));
        StreakState after = service.onLearningSessionCompleted(state, VN);

        assertThat(after.currentStreak()).isEqualTo(2);
    }

    @Test
    @DisplayName("TC-M2-052 / BR-27: tua 2 ngày thì BROKEN và còn khôi phục được")
    void twoDaysLaterIsBrokenAndRestorable() {
        MutableClock clock = new MutableClock(MORNING_10_NOV);
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());
        StreakState state = service.onLearningSessionCompleted(StreakState.NEW, VN);

        clock.advance(Duration.ofDays(2));

        assertThat(service.status(state, VN)).isEqualTo(StreakStatus.BROKEN);
        assertThat(service.canRestore(state, VN)).isTrue();
        assertThat(service.restoresLeft(state, VN)).isEqualTo(3);
    }

    @Test
    @DisplayName("TC-M2-053 / BR-27: khôi phục rồi học hôm nay thì chuỗi liền mạch")
    void restoreThenStudyKeepsChain() {
        MutableClock clock = new MutableClock(MORNING_10_NOV);
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());
        StreakState state = new StreakState(5, 5, 0, null, null, null, LocalDate.of(2026, 11, 8));

        StreakState restored = service.restore(state, VN);
        StreakState after = service.onLearningSessionCompleted(restored, VN);

        assertThat(restored.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 9));
        assertThat(after.currentStreak()).isEqualTo(6);
    }

    @Test
    @DisplayName("TC-M2-054 / BR-5, BR-11: 23:30 giờ VN vẫn là ngày hôm nay")
    void lateEveningStillCountsAsTheSameLocalDay() {
        // 2026-11-10 23:30 giờ VN = 16:30Z cùng ngày
        MutableClock clock = new MutableClock(Instant.parse("2026-11-10T16:30:00Z"));
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());

        StreakState after = service.onLearningSessionCompleted(StreakState.NEW, VN);

        assertThat(after.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 10));
    }

    @Test
    @DisplayName("TC-M2-055 / BR-5, BR-11: qua 00:00 giờ VN là đã sang ngày mới, dù UTC chưa")
    void pastLocalMidnightIsTheNextDayEvenWhenUtcIsNot() {
        // 2026-11-11 00:30 giờ VN = 2026-11-10 17:30Z — theo UTC vẫn là ngày 10
        MutableClock clock = new MutableClock(Instant.parse("2026-11-10T17:30:00Z"));
        StreakService service = new StreakService(clock, StreakPolicy.withDefaults());

        StreakState after = service.onLearningSessionCompleted(StreakState.NEW, VN);

        assertThat(after.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 11));
    }
}
