package com.pela.gamification.domain;

/**
 * Quy đổi kết quả một phiên học sang Star (BR-10, BR-16, BR-17, BR-18, BR-36).
 *
 * <p>BR-16 — phiên tính theo tỉ lệ đúng (Daily Challenge, Lesson Practice, Listening):
 * đúng 100% → 5 sao; ≥ 80% → 4; ≥ 60% → 3; ≥ 40% → 2; ≥ 20% → 1; dưới 20% → 0 sao.
 *
 * <p>BR-17 — Weekly Challenge: cùng thang BR-16 cho 0–5 sao, cộng 1 sao thưởng khi đúng 100%,
 * tối đa 6 sao.
 *
 * <p>BR-18 — Writing: điểm 0–100 do AI chấm đổi sang sao: ≥ 90 → 5; ≥ 75 → 4; ≥ 60 → 3;
 * ≥ 40 → 2; ≥ 20 → 1; dưới 20 → 0. Mốc cao nhất là 90 chứ không phải 100 vì AI rất ít khi cho
 * điểm tuyệt đối.
 *
 * <p>BR-36 — làm lại Lesson hoặc bài nghe: chỉ phần tăng so với kết quả tốt nhất trước đó được
 * cộng vào {@code star_total} và leaderboard.
 *
 * <p><strong>Không làm tròn tỉ lệ đúng.</strong> Phép so sánh là
 * {@code correctCount * 100 >= threshold * totalCount}, nên 11/15 = 73,3% nằm dưới mốc 80% và
 * được 3 sao. Cách này tránh hẳn chuyện chia số nguyên làm lệch kết quả, và nhất quán với giả
 * định "không làm tròn" mà Test Specification dùng cho mốc placement (câu hỏi mở Q1).
 *
 * <p>Các mốc phần trăm là giá trị cấu hình trong {@code SYSTEM_SETTING} chứ không phải hằng số
 * cứng (MNT-3), nên truyền vào qua constructor; {@link #withDefaults()} dùng giá trị mặc định của
 * SRS v4.3 mà Test Specification đang kiểm.
 */
public record StarRating(AccuracyBands accuracy, WritingBands writing) {

    /** Mốc phần trăm đúng cho 4, 3, 2 và 1 sao (BR-16). Mốc 5 sao luôn là đúng 100%. */
    public record AccuracyBands(int fourStar, int threeStar, int twoStar, int oneStar) {

        public AccuracyBands {
            requireDescending("AccuracyBands", fourStar, threeStar, twoStar, oneStar);
        }
    }

    /** Mốc điểm cho 5, 4, 3, 2 và 1 sao của Writing (BR-18). */
    public record WritingBands(int fiveStar, int fourStar, int threeStar, int twoStar, int oneStar) {

        public WritingBands {
            requireDescending("WritingBands", fiveStar, fourStar, threeStar, twoStar, oneStar);
        }
    }

    /** Số sao tối đa của một phiên thường (BR-10). */
    public static final int MAX_STARS = 5;

    /** Số sao tối đa của Weekly Challenge, đã tính sao thưởng (BR-10, BR-17). */
    public static final int MAX_WEEKLY_STARS = 6;

    /** Giá trị mặc định theo SRS v4.3 (AS-4, AS-6). */
    public static StarRating withDefaults() {
        return new StarRating(
                new AccuracyBands(80, 60, 40, 20),
                new WritingBands(90, 75, 60, 40, 20));
    }

    /**
     * BR-16 — số sao của một phiên tính theo tỉ lệ đúng.
     *
     * @throws IllegalArgumentException khi {@code totalCount} không dương, hoặc
     *     {@code correctCount} âm hoặc lớn hơn {@code totalCount}
     */
    public int forAccuracy(int correctCount, int totalCount) {
        if (totalCount <= 0) {
            throw new IllegalArgumentException("totalCount must be positive");
        }
        if (correctCount < 0 || correctCount > totalCount) {
            throw new IllegalArgumentException("correctCount must be between 0 and totalCount");
        }
        if (correctCount == totalCount) {
            return MAX_STARS;
        }
        if (atLeastPercent(correctCount, totalCount, accuracy.fourStar())) {
            return 4;
        }
        if (atLeastPercent(correctCount, totalCount, accuracy.threeStar())) {
            return 3;
        }
        if (atLeastPercent(correctCount, totalCount, accuracy.twoStar())) {
            return 2;
        }
        if (atLeastPercent(correctCount, totalCount, accuracy.oneStar())) {
            return 1;
        }
        return 0;
    }

    /** BR-17 — Weekly Challenge: thang BR-16 cộng 1 sao thưởng khi đúng 100%. */
    public int forWeekly(int correctCount, int totalCount) {
        int base = forAccuracy(correctCount, totalCount);
        return correctCount == totalCount ? base + 1 : base;
    }

    /**
     * BR-18 — số sao của một bài Writing đã chấm.
     *
     * @param score điểm chất lượng 0–100 do AI chấm
     * @throws IllegalArgumentException khi điểm ngoài khoảng 0–100
     */
    public int forWriting(int score) {
        if (score < 0 || score > 100) {
            throw new IllegalArgumentException("score must be between 0 and 100");
        }
        if (score >= writing.fiveStar()) {
            return 5;
        }
        if (score >= writing.fourStar()) {
            return 4;
        }
        if (score >= writing.threeStar()) {
            return 3;
        }
        if (score >= writing.twoStar()) {
            return 2;
        }
        if (score >= writing.oneStar()) {
            return 1;
        }
        return 0;
    }

    /**
     * BR-36 — số sao thực được cộng khi làm lại một Lesson hoặc bài nghe: chỉ phần vượt kết quả
     * tốt nhất trước đó. Làm lại kém hơn thì cộng 0, không bao giờ trừ.
     *
     * @param previousBest số sao tốt nhất đã đạt cho Lesson hoặc bài nghe đó; 0 khi chưa có
     * @param current      số sao của lần làm lại này
     * @throws IllegalArgumentException khi một trong hai giá trị âm
     */
    public static int replayIncrement(int previousBest, int current) {
        if (previousBest < 0 || current < 0) {
            throw new IllegalArgumentException("star ratings must not be negative");
        }
        return Math.max(0, current - previousBest);
    }

    /** {@code correct / total >= percent / 100} nhưng không chia, nên không làm tròn. */
    private static boolean atLeastPercent(int correctCount, int totalCount, int percent) {
        return (long) correctCount * 100 >= (long) percent * totalCount;
    }

    private static void requireDescending(String name, int... bands) {
        for (int i = 0; i < bands.length; i++) {
            if (bands[i] < 0 || bands[i] > 100) {
                throw new IllegalArgumentException(name + ": bands must be between 0 and 100");
            }
            if (i > 0 && bands[i] >= bands[i - 1]) {
                throw new IllegalArgumentException(name + ": bands must be strictly descending");
            }
        }
    }
}
