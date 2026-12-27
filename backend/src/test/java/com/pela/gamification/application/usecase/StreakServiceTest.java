package com.pela.gamification.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pela.gamification.application.port.in.StreakUseCase.StreakView;
import com.pela.gamification.application.port.out.GamificationStorePort;
import com.pela.gamification.domain.StreakPolicy;
import com.pela.gamification.domain.StreakState;
import com.pela.identity.application.port.in.GetCurrentUserUseCase;
import com.pela.identity.domain.UserAccount;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.application.port.out.TransactionPort;
import com.pela.support.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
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

    private static final UUID USER = UUID.randomUUID();

    /** 2026-11-10 08:00 giờ VN. */
    private static final Instant MORNING_10_NOV = Instant.parse("2026-11-10T01:00:00Z");

    private final GamificationStorePort store = mock(GamificationStorePort.class);
    private final MutableClock clock = new MutableClock(MORNING_10_NOV);
    private final SettingsPort settings = key ->
            StreakService.RESTORES_SETTING.equals(key) ? Optional.of("3") : Optional.empty();
    private final TransactionPort tx = new TransactionPort() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
            return work.get();
        }
    };

    private GamificationClock learnerClock;
    private StreakService service;
    private StreakState stored = StreakState.empty();

    @BeforeEach
    void setUp() {
        UserAccount learner = mock(UserAccount.class);
        when(learner.timezone()).thenReturn("Asia/Ho_Chi_Minh");
        GetCurrentUserUseCase users = mock(GetCurrentUserUseCase.class);
        when(users.currentUser(USER)).thenReturn(learner);
        when(store.findStreak(USER)).thenAnswer(i -> stored);
        when(store.lockStreak(USER)).thenAnswer(i -> stored);
        doAnswer(i -> stored = i.getArgument(1)).when(store).saveStreak(eq(USER), any());
        learnerClock = new GamificationClock(users, clock, settings);
        service = new StreakService(store, learnerClock, settings, tx);
    }

    /** Learner hoàn thành một phiên vào ngày local hiện tại. */
    private void study() {
        stored = StreakPolicy.recordActivity(stored, learnerClock.learnerToday(USER));
    }

    @Test
    @DisplayName("TC-M2-050 / BR-11: học buổi đầu tiên thì streak = 1 theo ngày local")
    void firstSessionUsesLocalDate() {
        study();

        StreakView view = service.streak(USER);

        assertThat(view.currentStreak()).isEqualTo(1);
        assertThat(view.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 10));
        assertThat(view.activeToday()).isTrue();
    }

    @Test
    @DisplayName("TC-M2-051 / BR-11: tua đồng hồ sang ngày kế tiếp thì streak + 1")
    void advancingOneDayIncrementsStreak() {
        study();
        clock.advance(Duration.ofDays(1));
        assertThat(service.streak(USER).activeToday()).isFalse();

        study();

        assertThat(service.streak(USER).currentStreak()).isEqualTo(2);
    }

    @Test
    @DisplayName("TC-M2-052 / BR-27: tua 2 ngày thì chuỗi đứt và còn khôi phục được")
    void twoDaysLaterIsBrokenAndRestorable() {
        study();
        clock.advance(Duration.ofDays(2));

        StreakView view = service.streak(USER);

        assertThat(view.currentStreak()).isZero();
        assertThat(view.restore().available()).isTrue();
        assertThat(view.restore().missedDate()).isEqualTo(LocalDate.of(2026, 11, 11));
        assertThat(view.restore().restoresUsed()).isZero();
        assertThat(view.restore().restoresPerMonth()).isEqualTo(3);
    }

    @Test
    @DisplayName("TC-M2-053 / BR-27: khôi phục rồi học hôm nay thì chuỗi liền mạch")
    void restoreThenStudyKeepsChain() {
        stored = new StreakState(5, 5, LocalDate.of(2026, 11, 8), 0, null, null, null);

        StreakView restored = service.restore(USER);
        study();

        assertThat(restored.currentStreak()).isEqualTo(5);
        assertThat(restored.lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 9));
        verify(store).markStreakDay(USER, LocalDate.of(2026, 11, 9), "restored");
        assertThat(service.streak(USER).currentStreak()).isEqualTo(6);
    }

    @Test
    @DisplayName("TC-M2-054 / BR-5, BR-11: 23:30 giờ VN vẫn là ngày hôm nay")
    void lateEveningStillCountsAsTheSameLocalDay() {
        study();
        // 08:00 + 15h30 = 23:30 giờ VN cùng ngày
        clock.advance(Duration.ofHours(15).plusMinutes(30));

        assertThat(service.streak(USER).activeToday()).isTrue();
    }

    @Test
    @DisplayName("TC-M2-055 / BR-5, BR-11: qua 00:00 giờ VN là đã sang ngày mới, dù UTC chưa")
    void pastLocalMidnightIsTheNextDayEvenWhenUtcIsNot() {
        study();
        // 2026-11-11 00:30 giờ VN = 2026-11-10 17:30Z — theo UTC vẫn là ngày 10
        clock.advance(Duration.ofHours(16).plusMinutes(30));
        assertThat(service.streak(USER).activeToday()).isFalse();

        study();

        assertThat(service.streak(USER).lastActiveDate()).isEqualTo(LocalDate.of(2026, 11, 11));
        assertThat(service.streak(USER).currentStreak()).isEqualTo(2);
    }
}
