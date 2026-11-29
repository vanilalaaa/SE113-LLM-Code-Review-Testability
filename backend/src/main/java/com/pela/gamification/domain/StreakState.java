package com.pela.gamification.domain;

import java.time.LocalDate;

/**
 * Trạng thái streak của một learner. Ứng 1-1 với bảng {@code streak} (BR-11, BR-27, Figure A-15).
 *
 * <p>Mọi ngày trong record này là ngày <em>local</em> của learner (BR-5): người gọi tự đổi
 * {@code Instant} sang {@code LocalDate} qua {@code ClockPort.today(zone)} rồi mới gọi
 * {@link StreakPolicy}.
 *
 * @param currentStreak  số ngày liên tiếp hiện tại; ≥ 0
 * @param longestStreak  chuỗi dài nhất từng đạt; ≥ {@code currentStreak}
 * @param restoresUsed   số lượt khôi phục đã dùng trong tháng {@code restoresMonth}
 * @param restoresMonth  ngày 01 của tháng đang đếm lượt khôi phục; null khi chưa dùng lượt nào
 * @param brokenStreak   độ dài chuỗi vừa đứt, chờ khôi phục; null khi không có. Xem ghi chú bên dưới
 * @param brokenOn       ngày bị lỡ; null khi không có. Xem ghi chú bên dưới
 * @param lastActiveDate ngày gần nhất learner hoàn thành một learning session; null khi chưa học
 *
 * @implNote Hai cột {@code brokenStreak} và {@code brokenOn} có trong schema V1 nhưng
 *     {@link StreakPolicy} không cần tới: trạng thái đứt/reset suy ra được từ
 *     {@code lastActiveDate} và ngày hôm nay. Giữ hai field để khớp bảng, luôn trả về null.
 *     Nhóm cần quyết định: bỏ hai cột, hay dùng chúng cho một job chạy đêm đánh dấu streak đứt.
 */
public record StreakState(
        int currentStreak,
        int longestStreak,
        int restoresUsed,
        LocalDate restoresMonth,
        Integer brokenStreak,
        LocalDate brokenOn,
        LocalDate lastActiveDate) {

    /** Learner chưa học buổi nào. */
    public static final StreakState NEW = new StreakState(0, 0, 0, null, null, null, null);

    public StreakState {
        if (currentStreak < 0) {
            throw new IllegalArgumentException("currentStreak must not be negative");
        }
        if (longestStreak < currentStreak) {
            throw new IllegalArgumentException("longestStreak must be >= currentStreak");
        }
        if (restoresUsed < 0) {
            throw new IllegalArgumentException("restoresUsed must not be negative");
        }
    }

    /** Tiện cho test và cho người gọi chỉ quan tâm ba field chính. */
    public static StreakState of(int currentStreak, LocalDate lastActiveDate) {
        return new StreakState(currentStreak, currentStreak, 0, null, null, null, lastActiveDate);
    }
}
