package com.pela.gamification.domain;

/**
 * Ba trạng thái của streak theo Figure A-15 (BR-11, BR-27).
 *
 * <p>Suy ra từ số ngày đã lỡ giữa {@code lastActiveDate} và ngày hôm nay, không lưu trong bảng.
 */
public enum StreakStatus {

    /** Chưa lỡ ngày nào: hôm nay hoặc hôm qua learner còn hoạt động. */
    ACTIVE,

    /** Lỡ đúng 1 ngày: còn có thể khôi phục trong hôm nay nếu còn lượt (BR-27). */
    BROKEN,

    /** Lỡ từ 2 ngày trở lên, hoặc chưa học buổi nào: chuỗi về 0 (BR-11). */
    RESET
}
