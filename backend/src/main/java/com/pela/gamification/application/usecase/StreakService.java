package com.pela.gamification.application.usecase;

import com.pela.gamification.domain.StreakPolicy;
import com.pela.gamification.domain.StreakState;
import com.pela.gamification.domain.StreakStatus;
import com.pela.shared.application.port.out.ClockPort;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Gamify.Streak use case (BR-11, BR-27): lấy ngày local qua {@link ClockPort} rồi giao luật cho
 * {@link StreakPolicy}.
 *
 * <p>Thời gian đi qua {@code ClockPort} chứ không gọi {@code LocalDate.now()}, nên test cố định
 * được ngày bằng {@code com.pela.support.MutableClock}.
 *
 * @implNote Bản tham chiếu cho SE113. Chưa có port lưu trữ: {@code StreakState} được truyền vào và
 *     trả ra. Khi backend làm module gamification thật thì thêm {@code StreakRepositoryPort} và
 *     adapter đọc/ghi bảng {@code streak} + {@code streak_day}, rồi gọi lại đúng các hàm dưới đây.
 */
public class StreakService {

    private final ClockPort clock;
    private final StreakPolicy policy;

    public StreakService(ClockPort clock, StreakPolicy policy) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    /** BR-11 — learner vừa hoàn thành một learning session. */
    public StreakState onLearningSessionCompleted(StreakState state, ZoneId zone) {
        return policy.recordActivity(state, clock.today(zone));
    }

    /** Trạng thái streak để hiển thị (Figure A-15). */
    public StreakStatus status(StreakState state, ZoneId zone) {
        return policy.statusOn(state, clock.today(zone));
    }

    /** BR-27 — nút khôi phục có bật được hay không. */
    public boolean canRestore(StreakState state, ZoneId zone) {
        return policy.canRestore(state, clock.today(zone));
    }

    /** BR-27 — số lượt khôi phục còn lại trong tháng. */
    public int restoresLeft(StreakState state, ZoneId zone) {
        return policy.restoresLeft(state, clock.today(zone));
    }

    /** BR-27 — learner bấm khôi phục streak. */
    public StreakState restore(StreakState state, ZoneId zone) {
        return policy.restore(state, clock.today(zone));
    }
}
