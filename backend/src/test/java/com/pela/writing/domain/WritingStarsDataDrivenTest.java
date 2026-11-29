package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/** AT-WR-01: số sao theo mốc điểm, dữ liệu nằm trong writing-stars-cases.csv (TC-WR-07, BR-18). */
class WritingStarsDataDrivenTest {

    private static final List<WritingGrading.StarBand> BANDS = List.of(
            new WritingGrading.StarBand(90, 5), new WritingGrading.StarBand(75, 4),
            new WritingGrading.StarBand(60, 3), new WritingGrading.StarBand(40, 2),
            new WritingGrading.StarBand(20, 1));

    @ParameterizedTest(name = "{0} / {1} / điểm {2}")
    @CsvFileSource(resources = "/writing-stars-cases.csv", numLinesToSkip = 1)
    void starsFromCsv(String tcId, String br, int score, int expectedStars, String ghiChu) {
        assertThat(WritingGrading.stars(score, BANDS))
                .as("%s (%s): %s", tcId, br, ghiChu)
                .isEqualTo(expectedStars);
    }
}
