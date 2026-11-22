package com.pela.gamification.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.gamification.domain.StarRating.AccuracyBands;
import com.pela.gamification.domain.StarRating.WritingBands;
import java.io.IOException;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Statement & branch coverage cho {@link StarRating} (Test Specification §3.2, chủ: Le Nguyen
 * Kieu Vy). Phủ bốn đơn vị trong bảng thiết kế: {@code forAccuracy} (BR-16, 6 nhánh kết quả),
 * {@code forWeekly} (BR-17, có và không có sao thưởng), {@code forWriting} (BR-18, 6 nhánh) và
 * {@code replayIncrement} (BR-36, hơn và không hơn kết quả tốt nhất).
 *
 * <p>Bốn test đầu là bảng quy đổi tham chiếu của PER-8, đọc từ test vector dùng chung với
 * frontend ({@code @pela/fixtures/star-cases.json}), nên hai phía không thể lệch nhau.
 */
class StarRatingTest {

    private static final Path FIXTURE = Path.of("../frontend/packages/fixtures/star-cases.json");

    private final StarRating rating = StarRating.withDefaults();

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
        assertThat(rating.forAccuracy(correct, total)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-WK-03 {0} — {1}")
    @MethodSource("weeklyCases")
    @DisplayName("TC-WK-03 / BR-17 / PER-8: thang sao Weekly Challenge kèm sao thưởng")
    void weeklyMatchesReferenceTable(String id, String desc, int correct, int total, int expected) {
        assertThat(rating.forWeekly(correct, total)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-WR-07 {0} — {1}")
    @MethodSource("writingCases")
    @DisplayName("TC-WR-07 / BR-18 / PER-8: thang sao Writing theo điểm 0-100")
    void writingMatchesReferenceTable(String id, String desc, int score, int expected) {
        assertThat(rating.forWriting(score)).as("%s — %s", id, desc).isEqualTo(expected);
    }

    @ParameterizedTest(name = "TC-LES-05 {0} — {1}")
    @MethodSource("replayCases")
    @DisplayName("TC-LES-05, TC-LS-05 / BR-36 / PER-8: làm lại chỉ cộng phần tăng")
    void replayMatchesReferenceTable(String id, String desc, int best, int current, int expected) {
        assertThat(StarRating.replayIncrement(best, current))
                .as("%s — %s", id, desc)
                .isEqualTo(expected);
    }

    // ------------------------------------------------------------------
    // Branch coverage từng nhánh
    // ------------------------------------------------------------------

    @Nested
    @DisplayName("forAccuracy (BR-16)")
    class Accuracy {

        @Test
        @DisplayName("TC-GM-01a / BR-16: không làm tròn, 11/15 = 73,3% chỉ được 3 sao")
        void doesNotRoundPercentageUp() {
            assertThat(rating.forAccuracy(11, 15)).isEqualTo(3);
            assertThat(rating.forAccuracy(12, 15)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-GM-01b / BR-16: 99% chưa phải 100% nên chỉ 4 sao")
        void fiveStarsNeedEveryAnswerCorrect() {
            assertThat(rating.forAccuracy(99, 100)).isEqualTo(4);
            assertThat(rating.forAccuracy(100, 100)).isEqualTo(StarRating.MAX_STARS);
        }

        @Test
        @DisplayName("TC-GM-01c / BR-16: tổng số câu bằng 0 thì báo lỗi")
        void zeroTotalIsRejected() {
            assertThatThrownBy(() -> rating.forAccuracy(0, 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("totalCount");
        }

        @Test
        @DisplayName("TC-GM-01d / BR-16: tổng số câu âm thì báo lỗi")
        void negativeTotalIsRejected() {
            assertThatThrownBy(() -> rating.forAccuracy(1, -5))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("totalCount");
        }

        @Test
        @DisplayName("TC-GM-01e / BR-16: số câu đúng âm thì báo lỗi")
        void negativeCorrectIsRejected() {
            assertThatThrownBy(() -> rating.forAccuracy(-1, 10))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("correctCount");
        }

        @Test
        @DisplayName("TC-GM-01f / BR-16: số câu đúng vượt tổng thì báo lỗi")
        void correctAboveTotalIsRejected() {
            assertThatThrownBy(() -> rating.forAccuracy(11, 10))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("correctCount");
        }

        @Test
        @DisplayName("TC-GM-01g / MNT-3: đổi mốc trong cấu hình thì kết quả đổi theo")
        void customBandsAreApplied() {
            StarRating strict = new StarRating(
                    new AccuracyBands(90, 70, 50, 30),
                    StarRating.withDefaults().writing());

            assertThat(strict.forAccuracy(80, 100)).isEqualTo(3);
            assertThat(strict.forAccuracy(90, 100)).isEqualTo(4);
        }
    }

    @Nested
    @DisplayName("forWeekly (BR-17)")
    class Weekly {

        @Test
        @DisplayName("TC-WK-03a / BR-17: đúng 100% được 6 sao")
        void perfectWeeklyEarnsBonusStar() {
            assertThat(rating.forWeekly(40, 40)).isEqualTo(StarRating.MAX_WEEKLY_STARS);
        }

        @Test
        @DisplayName("TC-WK-03b / BR-17: chưa đúng hết thì không có sao thưởng")
        void nonPerfectWeeklyHasNoBonus() {
            assertThat(rating.forWeekly(39, 40)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-WK-03c / BR-17: phần cơ bản của Weekly trùng thang BR-16")
        void weeklyBaseMatchesAccuracyScale() {
            assertThat(rating.forWeekly(25, 40)).isEqualTo(rating.forAccuracy(25, 40));
        }
    }

    @Nested
    @DisplayName("forWriting (BR-18)")
    class Writing {

        @Test
        @DisplayName("TC-WR-07a / BR-18: mốc 5 sao bắt đầu từ 90, không phải 100")
        void topBandStartsAtNinety() {
            assertThat(rating.forWriting(90)).isEqualTo(5);
            assertThat(rating.forWriting(89)).isEqualTo(4);
        }

        @Test
        @DisplayName("TC-WR-07b / BR-18: điểm âm thì báo lỗi")
        void negativeScoreIsRejected() {
            assertThatThrownBy(() -> rating.forWriting(-1))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("score");
        }

        @Test
        @DisplayName("TC-WR-07c / BR-18: điểm trên 100 thì báo lỗi")
        void scoreAboveHundredIsRejected() {
            assertThatThrownBy(() -> rating.forWriting(101))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("score");
        }

        @Test
        @DisplayName("TC-WR-07d / MNT-3: đổi mốc Writing trong cấu hình thì kết quả đổi theo")
        void customWritingBandsAreApplied() {
            StarRating lenient = new StarRating(
                    StarRating.withDefaults().accuracy(),
                    new WritingBands(80, 65, 50, 35, 15));

            assertThat(lenient.forWriting(80)).isEqualTo(5);
            assertThat(lenient.forWriting(19)).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("replayIncrement (BR-36)")
    class Replay {

        @Test
        @DisplayName("TC-LES-05a / BR-36: làm lại kém hơn thì cộng 0, không trừ")
        void worseReplayAwardsNothing() {
            assertThat(StarRating.replayIncrement(5, 2)).isZero();
        }

        @Test
        @DisplayName("TC-LES-05b / BR-36: sao âm thì báo lỗi")
        void negativeRatingsAreRejected() {
            assertThatThrownBy(() -> StarRating.replayIncrement(-1, 3))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> StarRating.replayIncrement(3, -1))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("Ràng buộc cấu hình mốc sao (MNT-3)")
    class BandInvariants {

        @Test
        @DisplayName("TC-GM-01h / MNT-3: mốc không giảm dần thì không tạo được cấu hình")
        void bandsMustDescend() {
            assertThatThrownBy(() -> new AccuracyBands(60, 80, 40, 20))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("descending");
            assertThatThrownBy(() -> new WritingBands(90, 75, 75, 40, 20))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("descending");
        }

        @Test
        @DisplayName("TC-GM-01i / MNT-3: mốc ngoài khoảng 0-100 thì không tạo được cấu hình")
        void bandsMustBePercentages() {
            assertThatThrownBy(() -> new AccuracyBands(120, 60, 40, 20))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("between 0 and 100");
            assertThatThrownBy(() -> new AccuracyBands(80, 60, 40, -1))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("between 0 and 100");
        }
    }
}
