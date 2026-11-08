package com.pela.writing.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Lab 2: Data-Flow Testing for TextAnalysis.splitSentences()")
class TextAnalysisDataFlowTest {

    @Test
    @DisplayName("TC-WR-DF-01: Def-Use (start=0, c-use: substring) - Standard period punctuation")
    void testSplitSentences_StandardPeriod() {
        String input = "PELA helps learners improve English. Practice daily for best results.";
        List<String> sentences = TextAnalysis.splitSentences(input);
        assertThat(sentences).hasSize(2).containsExactly("PELA helps learners improve English.", "Practice daily for best results.");
    }

    @Test
    @DisplayName("TC-WR-DF-02: Def-Use (end, p-use: isAbbreviation) - Skip sentence split on title abbreviation")
    void testSplitSentences_WithAbbreviation() {
        String input = "Dr. Evans assigned a new essay. Mr. Smith reviewed it.";
        List<String> sentences = TextAnalysis.splitSentences(input);
        assertThat(sentences).hasSize(2).containsExactly("Dr. Evans assigned a new essay.", "Mr. Smith reviewed it.");
    }

    @Test
    @DisplayName("TC-WR-DF-03: Def-Use (i, p-use: delimiter) - Split on question mark and exclamation mark")
    void testSplitSentences_MultipleDelimiters() {
        String input = "Are you ready? Let's start now! Excellent progress.";
        List<String> sentences = TextAnalysis.splitSentences(input);
        assertThat(sentences).hasSize(3).containsExactly("Are you ready?", "Let's start now!", "Excellent progress.");
    }

    @Test
    @DisplayName("TC-WR-DF-04: Def-Use (start, c-use: trim) - Handle leading and trailing whitespace padding")
    void testSplitSentences_WhitespaceHandling() {
        String input = "   First sentence with padding.    Second sentence with padding.   ";
        List<String> sentences = TextAnalysis.splitSentences(input);
        assertThat(sentences).hasSize(2).containsExactly("First sentence with padding.", "Second sentence with padding.");
    }

    @Test
    @DisplayName("TC-WR-DF-05: Def-Use (start, c-use: remainder) - Text without trailing sentence punctuation")
    void testSplitSentences_NoTrailingPunctuation() {
        String input = "Completed lesson one. This tail has no period";
        List<String> sentences = TextAnalysis.splitSentences(input);
        assertThat(sentences).hasSize(2).containsExactly("Completed lesson one.", "This tail has no period");
    }

    @Test
    @DisplayName("TC-WR-DF-06: Def-Use (start=0, p-use: empty guard) - Empty or null input string")
    void testSplitSentences_EmptyInput() {
        assertThat(TextAnalysis.splitSentences("")).isEmpty();
        assertThat(TextAnalysis.splitSentences("   ")).isEmpty();
        assertThat(TextAnalysis.splitSentences(null)).isEmpty();
    }
}
