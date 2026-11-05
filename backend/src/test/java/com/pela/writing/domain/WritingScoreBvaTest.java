package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.writing.domain.WritingGrading.CriterionScores;
import com.pela.writing.domain.WritingGrading.StarBand;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.junit.jupiter.params.provider.CsvSource;

/** EP + BVA cho CriterionScores.total() (4 tiêu chí 0–25) và WritingGrading.stars() (BR-18). */
class WritingScoreBvaTest {

    /** Mốc mặc định của setting star.writing_bands (V3). */
    private static final List<StarBand> DEFAULT_BANDS = List.of(
            new StarBand(90, 5), new StarBand(75, 4), new StarBand(60, 3), new StarBand(40, 2), new StarBand(20, 1));

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "total-all-zero, 0, 0, 0, 0, 0",
            "total-all-max, 25, 25, 25, 25, 100",
            "total-below-min, -1, 0, 0, 0, 0",
            "total-just-above-min, 1, 0, 0, 0, 1",
            "total-just-below-max, 24, 25, 25, 25, 99",
            "total-above-max, 26, 25, 25, 25, 100",
            "total-mixed-out-of-range, 10, 20, 30, -5, 55"
    })
    void totalClampsEachCriterionToZeroTo25(
            String id, int task, int coherence, int vocabulary, int grammar, int expected) {
        assertThat(new CriterionScores(task, coherence, vocabulary, grammar).total()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "stars-19, 19, 0",
            "stars-20, 20, 1",
            "stars-39, 39, 1",
            "stars-40, 40, 2",
            "stars-59, 59, 2",
            "stars-60, 60, 3",
            "stars-74, 74, 3",
            "stars-75, 75, 4",
            "stars-89, 89, 4",
            "stars-90, 90, 5",
            "stars-100, 100, 5"
    })
    void starsAtDefaultBandBoundaries(String id, int score, int expected) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expected);
    }

    /** Hành vi hiện tại: stars() không kiểm tra thang điểm, nên -1 → 0 và 101 → mốc cao nhất. */
    @ParameterizedTest(name = "[{0}]")
    @CsvSource({
            "stars-below-scale, -1, 0",
            "stars-above-scale, 101, 5"
    })
    void starsOutsideScoreScale(String id, int score, int expected) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expected);
    }

    @Test
    void starsWithEmptyBands() {
        assertThat(WritingGrading.stars(50, List.of())).isZero();
    }

    @Test
    void starsWithDuplicateMinScore() {
        List<StarBand> bands = List.of(new StarBand(60, 3), new StarBand(60, 2));

        assertThat(WritingGrading.stars(60, bands)).isEqualTo(3);
    }

    @Test
    void starsIsIndependentOfBandOrder() {
        List<StarBand> shuffled = List.of(new StarBand(20, 1), new StarBand(90, 5), new StarBand(60, 3));

        assertThat(WritingGrading.stars(75, shuffled)).isEqualTo(3);
        assertThat(WritingGrading.stars(75, shuffled.reversed())).isEqualTo(3);
    }

    @ParameterizedTest(name = "[{0}]")
    @CsvFileSource(resources = "/se113/uyen/stars_cases.csv", numLinesToSkip = 1)
    void starsMatchCsv(String id, int score, int expectedStars) {
        assertThat(WritingGrading.stars(score, DEFAULT_BANDS)).isEqualTo(expectedStars);
    }
}
