package com.pela.gamification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.gamification.domain.StarRatingPolicy.AccuracyBand;
import com.pela.gamification.domain.StarRatingPolicy.WritingBand;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Statement & branch coverage cho {@link StarRatingPolicy} (Test Specification §3.2, chủ: Le Nguyen
 * Kieu Vy). Phủ bốn đơn vị trong bảng thiết kế: {@code accuracy} (BR-16, 6 nhánh kết quả),
 * {@code weekly} (BR-17, có và không có sao thưởng), {@code writing} (BR-18, 6 nhánh) và
 * {@code replayIncrement} (BR-36, hơn và không hơn kết quả tốt nhất).
 *
 * <p>Bốn test đầu là bảng quy đổi tham chiếu của PER-8, đọc từ test vector dùng chung với
 * frontend ({@code @pela/fixtures/star-cases.json}), nên hai phía không thể lệch nhau.
 */
class StarRatingTest {

    private static final Path FIXTURE = Path.of("../frontend/packages/fixtures/star-cases.json");

    /** Mặc định của system_setting {@code star.bands} (AS-4). */
    private static final List<AccuracyBand> BANDS = accuracyBands(100, 80, 60, 40, 20);

    /** Mặc định của system_setting {@code star.writing_bands} (AS-4). */
    private static final List<WritingBand> WRITING_BANDS = writingBands(90, 75, 60, 40, 20);

    private static List<AccuracyBand> accuracyBands(int five, int four, int three, int two, int one) {
        return List.of(new AccuracyBand(five, 5), new AccuracyBand(four, 4), new AccuracyBand(three, 3),
                new AccuracyBand(two, 2), new AccuracyBand(one, 1));
    }

    private static List<WritingBand> writingBands(int five, int four, int three, int two, int one) {
        return List.of(new WritingBand(five, 5), new WritingBand(four, 4), new WritingBand(three, 3),
                new WritingBand(two, 2), new WritingBand(one, 1));
    }

    // ------------------------------------------------------------------
    // PER-8 — bảng quy đổi tham chiếu, dùng chung với frontend
    // ------------------------------------------------------------------

    static Stream<Arguments> accuracyCases() throws IOException {
        return casesFrom("accuracy_cases", "correct_count", "total_count", "expected_stars");
    }

    static Stream<Arguments> weeklyCases() throws IOException {
        return casesFrom("weekly_cases", "correct_count", "total_count", "expected_stars");
    }

    static Stream<Arguments> writingCases() throws IOException {
        return casesFrom("writing_cases", "score", "expected_stars");
    }

    static Stream<Arguments> replayCases() throws IOException {
        return casesFrom("replay_cases", "previous_best", "current", "expected_award");
    }

    private static Stream<Arguments> casesFrom(String group, String... fields) throws IOException {
        JsonNode root = new ObjectMapper().readTree(FIXTURE.toFile());
        return StreamSupport.stream(root.get(group).spliterator(), false).map(c -> {
            Object[] args = new Object[fields.length + 2];
            args[0] = c.get("id").asText();
            args[1] = c.get("description").asText();
            for (int i = 0; i < fields.length; i++) {
                args[i + 2] = c.get(fields[i]).asInt();
            }
            return Arguments.of(args);
        });
    }

    @ParameterizedTest(name = "TC-GM-01 {0} — {1}")
    @MethodSource("accuracyCases")
    @DisplayName("TC-GM-01 / BR-16 / PER-8: thang sao theo tỉ lệ đúng")
    void accuracyMatchesReferenceTable(String id, String desc, int correct, int total, int expected) {
        assertThat(StarRatingPolicy.accuracy(correct, total, BANDS)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-WK-03 {0} — {1}")
    @MethodSource("weeklyCases")
    @DisplayName("TC-WK-03 / BR-17 / PER-8: thang sao Weekly Challenge kèm sao thưởng")
    void weeklyMatchesReferenceTable(String id, String desc, int correct, int total, int expected) {
        assertThat(StarRatingPolicy.weekly(correct, total, BANDS, true)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-WR-07 {0} — {1}")
    @MethodSource("writingCases")
    @DisplayName("TC-WR-07 / BR-18 / PER-8: thang sao Writing theo điểm 0-100")
    void writingMatchesReferenceTable(String id, String desc, int score, int expected) {
        assertThat(StarRatingPolicy.writing(score, WRITING_BANDS)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-LES-05 {0} — {1}")
    @MethodSource("replayCases")
    @DisplayName("TC-LES-05, TC-LS-05 / BR-36 / PER-8: làm lại chỉ cộng phần tăng")
    void replayMatchesReferenceTable(String id, String desc, int best, int current, int expected) {
        assertThat(StarRatingPolicy.replayIncrement(current, best))
                .as("%s — %s", id, desc)
                .isEqualTo(expected);
    }

    // ------------------------------------------------------------------
    // Branch coverage từng nhánh
    // ------------------------------------------------------------------

    @Nested
    @DisplayName("accuracy (BR-16)")
    class Accuracy {

        @Test
        @DisplayName("TC-GM-01a / BR-16: không làm tròn, 11/15 = 73,3% chỉ được 3 sao")
        void doesNotRoundPercentageUp() {
            assertThat(StarRatingPolicy.accuracy(11, 15, BANDS)).isEqualTo(3);
            assertThat(StarRatingPolicy.accuracy(12, 15, BANDS)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-GM-01b / BR-16: 99% chưa phải 100% nên chỉ 4 sao")
        void fiveStarsNeedEveryAnswerCorrect() {
            assertThat(StarRatingPolicy.accuracy(99, 100, BANDS)).isEqualTo(4);
            assertThat(StarRatingPolicy.accuracy(100, 100, BANDS)).isEqualTo(StarRatingPolicy.MAX_STARS);
        }

        @Test
        @DisplayName("TC-GM-01c, TC-GM-01d / BR-16: tổng số câu bằng 0 hoặc âm thì 0 sao")
        void nonPositiveTotalEarnsNothing() {
            assertThat(StarRatingPolicy.accuracy(0, 0, BANDS)).isZero();
            assertThat(StarRatingPolicy.accuracy(1, -5, BANDS)).isZero();
        }

        @Test
        @DisplayName("TC-GM-01e, TC-GM-01f / BR-16: số câu đúng ngoài khoảng được chặn về 0..tổng")
        void correctCountIsClamped() {
            assertThat(StarRatingPolicy.accuracy(-1, 10, BANDS)).isZero();
            assertThat(StarRatingPolicy.accuracy(11, 10, BANDS)).isEqualTo(StarRatingPolicy.MAX_STARS);
        }

        @Test
        @DisplayName("TC-GM-01g / MNT-3: đổi mốc trong cấu hình thì kết quả đổi theo")
        void customBandsAreApplied() {
            List<AccuracyBand> strict = accuracyBands(100, 90, 70, 50, 30);

            assertThat(StarRatingPolicy.accuracy(80, 100, strict)).isEqualTo(3);
            assertThat(StarRatingPolicy.accuracy(90, 100, strict)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-GM-01h / MNT-3: thứ tự khai báo mốc không ảnh hưởng kết quả")
        void bandOrderDoesNotMatter() {
            assertThat(StarRatingPolicy.accuracy(85, 100, BANDS.reversed())).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("weekly (BR-17)")
    class Weekly {

        @Test
        @DisplayName("TC-WK-03a / BR-17: đúng 100% được 6 sao")
        void perfectWeeklyEarnsBonusStar() {
            assertThat(StarRatingPolicy.weekly(40, 40, BANDS, true)).isEqualTo(StarRatingPolicy.MAX_WEEKLY_STARS);
        }

        @Test
        @DisplayName("TC-WK-03b / BR-17: chưa đúng hết thì không có sao thưởng")
        void nonPerfectWeeklyHasNoBonus() {
            assertThat(StarRatingPolicy.weekly(39, 40, BANDS, true)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-WK-03c / BR-17: phần cơ bản của Weekly trùng thang BR-16")
        void weeklyBaseMatchesAccuracyScale() {
            assertThat(StarRatingPolicy.weekly(25, 40, BANDS, true)).isEqualTo(StarRatingPolicy.accuracy(25, 40, BANDS));
        }
    }

    @Nested
    @DisplayName("writing (BR-18)")
    class Writing {

        @Test
        @DisplayName("TC-WR-07a / BR-18: mốc 5 sao bắt đầu từ 90, không phải 100")
        void topBandStartsAtNinety() {
            assertThat(StarRatingPolicy.writing(90, WRITING_BANDS)).isEqualTo(5);
            assertThat(StarRatingPolicy.writing(89, WRITING_BANDS)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-WR-07b / BR-18: điểm âm thì 0 sao")
        void negativeScoreEarnsNothing() {
            assertThat(StarRatingPolicy.writing(-1, WRITING_BANDS)).isZero();
        }

        @Test
        @DisplayName("TC-WR-07c / BR-18: điểm trên 100 không vượt 5 sao")
        void scoreAboveHundredIsCapped() {
            assertThat(StarRatingPolicy.writing(101, WRITING_BANDS)).isEqualTo(StarRatingPolicy.MAX_STARS);
        }

        @Test
        @DisplayName("TC-WR-07d / MNT-3: đổi mốc Writing trong cấu hình thì kết quả đổi theo")
        void customWritingBandsAreApplied() {
            List<WritingBand> lenient = writingBands(80, 65, 50, 35, 15);

            assertThat(StarRatingPolicy.writing(80, lenient)).isEqualTo(5);
            assertThat(StarRatingPolicy.writing(19, lenient)).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("replayIncrement (BR-36)")
    class Replay {

        @Test
        @DisplayName("TC-LES-05a / BR-36: làm lại kém hơn thì cộng 0, không trừ")
        void worseReplayAwardsNothing() {
            assertThat(StarRatingPolicy.replayIncrement(2, 5)).isZero();
        }

        @Test
        @DisplayName("TC-LES-05b / BR-36: lần đầu (chưa có kết quả tốt nhất) hoặc giá trị âm được coi là 0")
        void missingOrNegativeBestCountsAsZero() {
            assertThat(StarRatingPolicy.replayIncrement(3, null)).isEqualTo(3);
            assertThat(StarRatingPolicy.replayIncrement(3, -1)).isEqualTo(3);
            assertThat(StarRatingPolicy.replayIncrement(-1, 3)).isZero();
        }
    }
}
