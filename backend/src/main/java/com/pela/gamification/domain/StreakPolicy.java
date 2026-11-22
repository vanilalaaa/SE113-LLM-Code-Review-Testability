package com.pela.gamification.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Gamify.Streak: tăng, đứt và khôi phục streak (BR-11, BR-27; Figure A-15).
 *
 * <p>BR-11 — streak tăng 1 cho mỗi ngày local liên tiếp mà learner hoàn thành ít nhất một
 * learning session trước 00:00. Lỡ một ngày thì streak về 0, trừ khi khôi phục theo BR-27.
 *
 * <p>BR-27 — khôi phục được tối đa {@code restoresPerMonth} lượt mỗi tháng local (bộ đếm reset
 * ngày 01), chỉ khi lỡ <em>đúng</em> một ngày, và phải dùng trước 23:59 của ngày kế tiếp. Ngày lỡ
 * được đánh dấu "restored"; learner vẫn phải hoàn thành một hoạt động hôm nay để streak tăng.
 * Lỡ từ 2 ngày trở lên thì streak về 0.
 *
 * <p>Ngưỡng {@code restoresPerMonth} đọc từ {@code system_setting} khoá
 * {@code streak.restores_per_month} (mặc định 3), giống cách {@code LockoutPolicy} nhận ngưỡng.
 *
 * <p>Lớp thuần Java: không gọi {@code LocalDate.now()}, người gọi truyền {@code today} vào
 * (ArchitectureTest kiểm tra điều này).
 */
public record StreakPolicy(int restoresPerMonth) {

    /** Giá trị mặc định của {@code streak.restores_per_month} trong V1__init.sql. */
    public static final int DEFAULT_RESTORES_PER_MONTH = 3;

    public StreakPolicy {
        if (restoresPerMonth < 0) {
            throw new IllegalArgumentException("restoresPerMonth must not be negative");
        }
    }

    public static StreakPolicy withDefaults() {
        return new StreakPolicy(DEFAULT_RESTORES_PER_MONTH);
    }

    /** Trạng thái streak tính tại ngày {@code today} (Figure A-15). */
    public StreakStatus statusOn(StreakState state, LocalDate today) {
        requireNotBeforeLastActivity(state, today);
        if (state.lastActiveDate() == null) {
            return StreakStatus.RESET;
        }
        long missed = daysMissed(state.lastActiveDate(), today);
        if (missed <= 0) {
            return StreakStatus.ACTIVE;
        }
        if (missed == 1) {
            return StreakStatus.BROKEN;
        }
        return StreakStatus.RESET;
    }

    /**
     * BR-11 — ghi nhận learner hoàn thành một learning session trong ngày {@code today}.
     *
     * <p>Gọi nhiều lần trong cùng một ngày không cộng trùng.
     */
    public StreakState recordActivity(StreakState state, LocalDate today) {
        requireNotBeforeLastActivity(state, today);
        if (today.equals(state.lastActiveDate())) {
            return state;
        }
        if (state.lastActiveDate() == null) {
            return activatedWith(state, 1, today);
        }
        long gap = ChronoUnit.DAYS.between(state.lastActiveDate(), today);
        int next = gap == 1 ? state.currentStreak() + 1 : 1;
        return activatedWith(state, next, today);
    }

    /** BR-27 — số lượt khôi phục còn lại trong tháng của ngày {@code today}. */
    public int restoresLeft(StreakState state, LocalDate today) {
        int used = firstDayOfMonth(today).equals(state.restoresMonth()) ? state.restoresUsed() : 0;
        return Math.max(0, restoresPerMonth - used);
    }

    /** BR-27 — hôm nay có khôi phục được chuỗi đã đứt hay không. */
    public boolean canRestore(StreakState state, LocalDate today) {
        return statusOn(state, today) == StreakStatus.BROKEN && restoresLeft(state, today) > 0;
    }

    /**
     * BR-27 — dùng một lượt khôi phục. Ngày lỡ được đánh dấu "restored" nên chuỗi liền mạch tới
     * ngày đó; {@code currentStreak} chưa tăng, learner còn phải học hôm nay.
     *
     * @throws IllegalStateException khi {@link #canRestore} trả về false
     */
    public StreakState restore(StreakState state, LocalDate today) {
        if (!canRestore(state, today)) {
            throw new IllegalStateException("Streak is not restorable on " + today);
        }
        LocalDate month = firstDayOfMonth(today);
        int used = month.equals(state.restoresMonth()) ? state.restoresUsed() + 1 : 1;
        LocalDate restoredDay = state.lastActiveDate().plusDays(1);
        return new StreakState(
                state.currentStreak(),
                state.longestStreak(),
                used,
                month,
                null,
                null,
                restoredDay);
    }

    private static StreakState activatedWith(StreakState state, int streak, LocalDate today) {
        return new StreakState(
                streak,
                Math.max(state.longestStreak(), streak),
                state.restoresUsed(),
                state.restoresMonth(),
                null,
                null,
                today);
    }

    /** Số ngày bị lỡ giữa hai mốc: cùng ngày hoặc liền ngày là 0 ngày lỡ. */
    private static long daysMissed(LocalDate lastActive, LocalDate today) {
        return ChronoUnit.DAYS.between(lastActive, today) - 1;
    }

    private static LocalDate firstDayOfMonth(LocalDate day) {
        return day.withDayOfMonth(1);
    }

    private static void requireNotBeforeLastActivity(StreakState state, LocalDate today) {
        if (state.lastActiveDate() != null && today.isBefore(state.lastActiveDate())) {
            throw new IllegalArgumentException("today must not be before lastActiveDate");
        }
    }
}
