package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/** AT-WR-02: tổng điểm bốn tiêu chí, kẹp 0–25 từng tiêu chí; dữ liệu trong writing-criteria-cases.csv (TC-GM-13). */
class WritingCriteriaDataDrivenTest {

    @ParameterizedTest(name = "{0} / {1} / {7}")
    @CsvFileSource(resources = "/writing-criteria-cases.csv", numLinesToSkip = 1)
    void totalFromCsv(String tcId, String br, int task, int coherence, int vocabulary, int grammar,
            int expectedTotal, String ghiChu) {
        assertThat(new WritingGrading.CriterionScores(task, coherence, vocabulary, grammar).total())
                .as("%s (%s): %s", tcId, br, ghiChu)
                .isEqualTo(expectedTotal);
    }
}
