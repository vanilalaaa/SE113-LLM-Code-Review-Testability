package com.pela.writing.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Lab 3: Data-Driven Automated Testing for TextAnalysis")
class TextAnalysisParameterizedTest {

    @ParameterizedTest(name = "[{index}] Input: \"{0}\" -> Expected Count: {1}")
    @CsvFileSource(resources = "/se113/thinh/text_analysis_cases.csv", numLinesToSkip = 1)
    @DisplayName("AT-WR-01: Automated execution of sentence splitting against external CSV dataset")
    void testSplitSentences_DataDriven(String rawInput, int expectedCount, String expectedFirstSentence) {
        List<String> sentences = TextAnalysis.splitSentences(rawInput).stream().map(TextAnalysis.Sentence::text).toList();
        assertThat(sentences).hasSize(expectedCount);
        if (expectedCount > 0) {
            assertThat(sentences.get(0)).isEqualTo(expectedFirstSentence);
        }
    }
}
