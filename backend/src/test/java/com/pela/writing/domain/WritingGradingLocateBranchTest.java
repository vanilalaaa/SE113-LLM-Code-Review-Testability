package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.writing.domain.WritingGrading.AiIssue;
import com.pela.writing.domain.WritingGrading.IssueCategory;
import com.pela.writing.domain.WritingGrading.LocatedIssue;
import com.pela.writing.domain.WritingGrading.Severity;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * SE113 branch tests for WritingGrading.locate(). Targets the branches that the existing
 * WritingGradingTest does not reach (JaCoCo report at commit f9ce0cf): null/blank original,
 * null suggestion/explanation, negative sentence index, and a match that crosses a sentence boundary.
 */
class WritingGradingLocateBranchTest {

    private static final String TEXT = "I goes to school every day. My school is big. I like my school very much.";

    private static List<LocatedIssue> locate(AiIssue... issues) {
        return WritingGrading.locate(TEXT, TextAnalysis.splitSentences(TEXT), List.of(issues));
    }

    @Test
    void issueWithNullOriginalIsDropped() {
        assertThat(locate(new AiIssue(0, null, "fix", "grammar", "error", "giải thích"))).isEmpty();
    }

    @Test
    void issueWithBlankOriginalIsDropped() {
        assertThat(locate(new AiIssue(0, "   ", "fix", "grammar", "error", "giải thích"))).isEmpty();
    }

    @Test
    void nullSuggestionAndExplanationAreStoredAsEmptyStrings() {
        List<LocatedIssue> located = locate(new AiIssue(0, "goes", null, "grammar", "error", null));

        assertThat(located).hasSize(1);
        assertThat(located.get(0).suggestion()).isEmpty();
        assertThat(located.get(0).explanationVi()).isEmpty();
        assertThat(located.get(0).category()).isEqualTo(IssueCategory.GRAMMAR);
        assertThat(located.get(0).severity()).isEqualTo(Severity.ERROR);
    }

    @Test
    void negativeSentenceIndexFallsBackToUniqueOccurrenceInText() {
        List<LocatedIssue> located = locate(new AiIssue(-1, "goes", "fix", "grammar", "error", "giải thích"));

        assertThat(located).hasSize(1);
        assertThat(located.get(0).sentenceIndex()).isZero();
        assertThat(located.get(0).start()).isEqualTo(2);
        assertThat(located.get(0).end()).isEqualTo(6);
    }

    @Test
    void uniqueMatchCrossingSentenceBoundaryIsDropped() {
        // "day. My" occurs once in TEXT but spans the end of sentence 0 and the start of sentence 1,
        // so findUniqueInText finds no sentence that contains it and the issue is skipped.
        assertThat(locate(new AiIssue(0, "day. My", "fix", "grammar", "error", "giải thích"))).isEmpty();
    }

    @Test
    void outOfRangeSentenceIndexFallsBackToUniqueOccurrenceInText() {
        List<LocatedIssue> located = locate(new AiIssue(5, "goes", "fix", "grammar", "error", "giải thích"));

        assertThat(located).hasSize(1);
        assertThat(located.get(0).sentenceIndex()).isZero();
        assertThat(TEXT.substring(located.get(0).start(), located.get(0).end())).isEqualTo("goes");
    }

    @Test
    void textWithDifferentCaseIsDroppedWhenSentenceIndexDoesNotContainIt() {
        // Lab 2 Function1 UTCID10: "MY SCHOOL" is not in sentence 0, and the fallback search is case-sensitive,
        // so no sentence contains it and the issue is dropped.
        assertThat(locate(new AiIssue(0, "MY SCHOOL", "fix", "grammar", "error", "giải thích"))).isEmpty();
    }

    @Test
    void aiSuggestionSeverityIsKeptAsSuggestionForNonStyleCategory() {
        List<LocatedIssue> located = locate(new AiIssue(0, "goes", "fix", "grammar", "suggestion", "giải thích"));

        assertThat(located).hasSize(1);
        assertThat(located.get(0).severity()).isEqualTo(Severity.SUGGESTION);
    }
}
