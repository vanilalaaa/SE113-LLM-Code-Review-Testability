package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.writing.domain.WritingGrading.CriterionScores;
import com.pela.writing.domain.WritingGrading.StarBand;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;

/** EP + BVA cho CriterionScores.total() (4 tiêu chí 0–25) và WritingGrading.stars() (BR-18). */
class WritingScoreBvaTest {

    /** Mốc mặc định của setting star.writing_bands (V3). */
    private static final List<StarBand> DEFAULT_BANDS = List.of(
            new StarBand(90, 5), new StarBand(75, 4), new StarBand(60, 3), new StarBand(40, 2), new StarBand(20, 1));

    @ParameterizedTest(name = "[{0}] criteria {1}/{2}/{3}/{4} -> {5}")
    @CsvSource({
            "TC-GM-13, 0, 0, 0, 0, 0",
            "TC-GM-13, 25, 25, 25, 25, 100",
            "TC-GM-13, -1, 0, 0, 0, 0",
            "TC-GM-13, 1, 0, 0, 0, 1",
            "TC-GM-13, 24, 25, 25, 25, 99",
            "TC-GM-13, 26, 25, 25, 25, 100",
            "TC-GM-13, 10, 20, 30, -5, 55"
    })
    void totalClampsEachCriterionToZeroTo25(
            String id, int task, int coherence, int vocabulary, int grammar, int expected) {
        assertThat(new CriterionScores(task, coherence, vocabulary, grammar).total()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{0}] score {1}")
    @CsvSource({
            "TC-GM-12, 19, 0",
            "TC-GM-12, 20, 1",
            "TC-GM-12, 39, 1",
            "TC-GM-12, 40, 2",
            "TC-GM-12, 59, 2",
            "TC-GM-12, 60, 3",
            "TC-GM-12, 74, 3",
            "TC-GM-12, 75, 4",
            "TC-GM-12, 89, 4",
            "TC-GM-12, 90, 5",
            "TC-GM-12, 100, 5"
    })
    void starsAtDefaultBandBoundaries(String id, int score, int expected) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expected);
    }

    /** Hành vi hiện tại: stars() không kiểm tra thang điểm, nên -1 → 0 và 101 → mốc cao nhất. */
    @ParameterizedTest(name = "[{0}] score {1}")
    @CsvSource({
            "TC-GM-14, -1, 0",
            "TC-GM-14, 101, 5"
    })
    void starsOutsideScoreScale(String id, int score, int expected) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expected);
    }

    @Test
    @DisplayName("[TC-GM-15] empty band list gives 0 stars")
    void starsWithEmptyBands() {
        assertThat(WritingGrading.stars(50, List.of())).isZero();
    }

    @Test
    @DisplayName("[TC-GM-15] duplicate minScore takes the first band")
    void starsWithDuplicateMinScore() {
        List<StarBand> bands = List.of(new StarBand(60, 3), new StarBand(60, 2));

        assertThat(WritingGrading.stars(60, bands)).isEqualTo(3);
    }

    @Test
    @DisplayName("[TC-GM-15] result does not depend on band order")
    void starsIsIndependentOfBandOrder() {
        List<StarBand> shuffled = List.of(new StarBand(20, 1), new StarBand(90, 5), new StarBand(60, 3));

        assertThat(WritingGrading.stars(75, shuffled)).isEqualTo(3);
        assertThat(WritingGrading.stars(75, shuffled.reversed())).isEqualTo(3);
    }

    @ParameterizedTest(name = "[{0}] score {1}")
    @CsvFileSource(resources = "/se113/uyen/stars_cases.csv", numLinesToSkip = 1)
    void starsMatchCsv(String id, int score, int expectedStars) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expectedStars);
    }
}
