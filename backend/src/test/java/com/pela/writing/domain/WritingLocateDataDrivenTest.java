package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.writing.domain.WritingGrading.AiIssue;
import com.pela.writing.domain.WritingGrading.LocatedIssue;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/** AT-WR-03: định vị issue; dữ liệu trong writing-locate-cases.csv (TC-WR-06, UC-23 bước 4). */
class WritingLocateDataDrivenTest {

    private static final String TEXT = "I goes to school every day. My school is big. I like my school very much.";

    @ParameterizedTest(name = "{0} / {1} / {7}")
    @CsvFileSource(resources = "/writing-locate-cases.csv", numLinesToSkip = 1)
    void locateFromCsv(String tcId, String br, String original, int sentenceIndex, String category,
            String expectedStart, String expectedEnd, String ghiChu) {
        List<LocatedIssue> located = WritingGrading.locate(TEXT, TextAnalysis.splitSentences(TEXT),
                List.of(new AiIssue(sentenceIndex, original, "fix", category, "error", "giải thích")));

        String label = tcId + " (" + br + "): " + ghiChu;
        if ("DROP".equals(expectedStart)) {
            assertThat(located).as(label).isEmpty();
        } else {
            assertThat(located).as(label).hasSize(1);
            assertThat(located.get(0).start()).as(label).isEqualTo(Integer.parseInt(expectedStart));
            assertThat(located.get(0).end()).as(label).isEqualTo(Integer.parseInt(expectedEnd));
        }
    }
}
