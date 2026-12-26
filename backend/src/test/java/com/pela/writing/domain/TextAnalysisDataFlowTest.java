package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.pela.writing.domain.TextAnalysis.Sentence;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * SE113 Lab 1–2 (Thinh): data-flow (all-defs / all-uses) cho TextAnalysis.splitSentences,
 * isAbbreviation (private, kiểm gián tiếp) và phần trim trong add(). UC-23 bước 1, Writing.Grade.Pipeline.
 */
@DisplayName("Lab 1-2: Data-flow testing of TextAnalysis.splitSentences")
class TextAnalysisDataFlowTest {

    private static List<String> texts(String input) {
        return TextAnalysis.splitSentences(input).stream().map(Sentence::text).toList();
    }

    private static List<Integer> indexes(String input) {
        return TextAnalysis.splitSentences(input).stream().map(Sentence::index).toList();
    }

    /** Lab 1, sheet WR_TextAnalysis: đúng đầu vào và kết quả mong đợi của TC-WR-15 đến 22. */
    @Nested
    @DisplayName("Lab 1: TC-WR-15 to TC-WR-22")
    class Lab1 {

        @Test
        @DisplayName("TC-WR-15: null or empty text -> empty list, no exception")
        void tcWr15_nullOrEmpty() {
            assertThatCode(() -> TextAnalysis.splitSentences(null)).doesNotThrowAnyException();
            assertThat(TextAnalysis.splitSentences(null)).isEmpty();
            assertThat(TextAnalysis.splitSentences("")).isEmpty();
        }

        @Test
        @DisplayName("TC-WR-16: one sentence ending with a dot")
        void tcWr16_simpleSentence() {
            assertThat(texts("Hello world.")).containsExactly("Hello world.");
        }

        @Test
        @DisplayName("TC-WR-17: . ! ? terminators")
        void tcWr17_multipleTerminators() {
            assertThat(texts("Hello! How are you? I am fine."))
                    .containsExactly("Hello!", "How are you?", "I am fine.");
        }

        @Test
        @DisplayName("TC-WR-18: abbreviations Dr. and p.m. do not split")
        void tcWr18_abbreviations() {
            assertThat(texts("Dr. Smith arrived at 5 p.m. today."))
                    .containsExactly("Dr. Smith arrived at 5 p.m. today.");
        }

        @Test
        @DisplayName("TC-WR-19: leading and trailing spaces are trimmed")
        void tcWr19_trim() {
            assertThat(texts(" Sentence one. Sentence two. "))
                    .containsExactly("Sentence one.", "Sentence two.");
        }

        @Test
        @DisplayName("TC-WR-20: decimal number 3.50 does not split")
        void tcWr20_decimal() {
            assertThat(texts("The price is $3.50 per item. It is cheap."))
                    .containsExactly("The price is $3.50 per item.", "It is cheap.");
        }

        @Test
        @DisplayName("TC-WR-21: quoted sentence stays intact, 2 sentences")
        void tcWr21_quotes() {
            assertThat(texts("He said, \"Hello there.\" Then he left."))
                    .containsExactly("He said, \"Hello there.\"", "Then he left.");
        }

        @Test
        @DisplayName("TC-WR-22: last sentence without terminator is kept")
        void tcWr22_noFinalTerminator() {
            assertThat(texts("First sentence. Second sentence without dot"))
                    .containsExactly("First sentence.", "Second sentence without dot");
        }
    }

    /** Lab 2, sheet UT-WR-SPLIT (UTCID01–11). */
    @Nested
    @DisplayName("Lab 2: UT-WR-SPLIT")
    class Split {

        @Test
        void splitSentences_singleSentenceWithPeriod() {
            assertThat(texts("I like apples.")).containsExactly("I like apples.");
            assertThat(indexes("I like apples.")).containsExactly(0);
        }

        @Test
        void splitSentences_twoSentences() {
            String in = "I like apples. Do you like pears?";
            assertThat(texts(in)).containsExactly("I like apples.", "Do you like pears?");
            assertThat(indexes(in)).containsExactly(0, 1);
        }

        @Test
        void splitSentences_abbreviationDoesNotSplit() {
            assertThat(texts("Mr. Smith lives in Hanoi.")).containsExactly("Mr. Smith lives in Hanoi.");
            assertThat(indexes("Mr. Smith lives in Hanoi.")).containsExactly(0);
        }

        @Test
        void splitSentences_abbreviationThenRealEnd() {
            String in = "I met Dr. Lee. He was kind.";
            assertThat(texts(in)).containsExactly("I met Dr. Lee.", "He was kind.");
            assertThat(indexes(in)).containsExactly(0, 1);
        }

        @Test
        void splitSentences_noTerminator() {
            assertThat(texts("I like apples")).containsExactly("I like apples");
            assertThat(indexes("I like apples")).containsExactly(0);
        }

        @Test
        void splitSentences_whitespaceAroundSentences() {
            String in = "  Hello there.   \n  How are you?  ";
            assertThat(texts(in)).containsExactly("Hello there.", "How are you?");
            assertThat(indexes(in)).containsExactly(0, 1);
        }

        @Test
        void splitSentences_emptyText() {
            assertThat(TextAnalysis.splitSentences("")).isEmpty();
        }

        @Test
        void splitSentences_blankText() {
            assertThat(TextAnalysis.splitSentences("   ")).isEmpty();
        }

        @Test
        void splitSentences_consecutiveTerminators() {
            assertThat(texts("Wait!! Really?")).containsExactly("Wait!!", "Really?");
            assertThat(indexes("Wait!! Really?")).containsExactly(0, 1);
        }

        @Test
        void splitSentences_singleExclamation() {
            assertThat(texts("Hello!")).containsExactly("Hello!");
            assertThat(indexes("Hello!")).containsExactly(0);
        }

        @Test
        void splitSentences_threeSentence() {
            String in = "Really? Yes. Fine!";
            assertThat(texts(in)).containsExactly("Really?", "Yes.", "Fine!");
            assertThat(indexes(in)).containsExactly(0, 1, 2);
        }
    }

    /** Lab 2, sheet UT-WR-ABBR (UTCID01–05); isAbbreviation là private nên kiểm qua splitSentences. */
    @Nested
    @DisplayName("Lab 2: UT-WR-ABBR")
    class Abbreviation {

        @Test
        void isAbbreviation_titleBeforeName() {
            assertThat(texts("Mr. Smith left.")).containsExactly("Mr. Smith left.");
        }

        @Test
        void isAbbreviation_twoAbbreviations() {
            assertThat(texts("Dr. Lee met Mr. Tran.")).containsExactly("Dr. Lee met Mr. Tran.");
        }

        @Test
        void isAbbreviation_abbreviationThenSentenceEnd() {
            assertThat(texts("I met Dr. Lee. He left.")).containsExactly("I met Dr. Lee.", "He left.");
        }

        @Test
        void isAbbreviation_ordinaryWordEndsSentence() {
            assertThat(texts("It is late. Go home.")).containsExactly("It is late.", "Go home.");
        }

        @Test
        void isAbbreviation_abbreviationAtEndOfText() {
            assertThat(texts("Mr.")).containsExactly("Mr.");
            assertThat(indexes("Mr.")).containsExactly(0);
        }
    }

    /** Lab 2, sheet UT-WR-TRIM (UTCID01–06): vòng trim trong add(). */
    @Nested
    @DisplayName("Lab 2: UT-WR-TRIM")
    class Trim {

        @Test
        void trim_noWhitespace() {
            assertThat(texts("Hi there.")).containsExactly("Hi there.");
        }

        @Test
        void trim_leadingSpaces() {
            assertThat(texts("  Hi there.")).containsExactly("Hi there.");
            Sentence s = TextAnalysis.splitSentences("  Hi there.").get(0);
            assertThat(s.start()).isEqualTo(2);
        }

        @Test
        void trim_trailingSpaces() {
            assertThat(texts("Hi there.  ")).containsExactly("Hi there.");
            Sentence s = TextAnalysis.splitSentences("Hi there.  ").get(0);
            assertThat(s.end()).isEqualTo(9);
        }

        @Test
        void trim_tabsAndNewline() {
            assertThat(texts("\tHi there.\n")).containsExactly("Hi there.");
        }

        @Test
        void trim_repeatedNewlinesBetween() {
            assertThat(texts("Hi.\n\n\nBye.")).containsExactly("Hi.", "Bye.");
            assertThat(indexes("Hi.\n\n\nBye.")).containsExactly(0, 1);
        }

        @Test
        void trim_blankText() {
            assertThat(TextAnalysis.splitSentences("   ")).isEmpty();
        }
    }
}
