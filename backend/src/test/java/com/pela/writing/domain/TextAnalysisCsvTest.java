package com.pela.writing.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.writing.domain.TextAnalysis.Sentence;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

/**
 * SE113 Lab 3 (Thinh), sheet AT-WR (2): test data-driven của TextAnalysis đọc từ CSV.
 * Cột: id, text, expectedSentences, expectedIndexes, type. Giá trị danh sách cách nhau bằng |;
 * trong cột text, \n và \t viết dạng chữ và được test đổi thành ký tự thật.
 */
@DisplayName("Lab 3: CSV data-driven tests of TextAnalysis")
class TextAnalysisCsvTest {

    private static final String DIR = "/se113/thinh/";
    private static final List<String> FILES = List.of(
            "split_sentences.csv", "abbreviation_cases.csv", "whitespace_cases.csv", "mutation_cases.csv");
    private static final String HEADER = "id,text,expectedSentences,expectedIndexes,type";

    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = DIR + "split_sentences.csv", numLinesToSkip = 1)
    void splitSentences_fromCsv(String id, String text, String expectedSentences, String expectedIndexes, String type) {
        check(text, expectedSentences, expectedIndexes);
    }

    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = DIR + "abbreviation_cases.csv", numLinesToSkip = 1)
    void abbreviation_fromCsv(String id, String text, String expectedSentences, String expectedIndexes, String type) {
        check(text, expectedSentences, expectedIndexes);
    }

    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = DIR + "whitespace_cases.csv", numLinesToSkip = 1)
    void whitespace_fromCsv(String id, String text, String expectedSentences, String expectedIndexes, String type) {
        check(text, expectedSentences, expectedIndexes);
    }

    /** Mỗi dòng diệt một mutant PIT còn sống sau ba file trên (AT-WR-11). */
    @ParameterizedTest(name = "{0}")
    @CsvFileSource(resources = DIR + "mutation_cases.csv", numLinesToSkip = 1)
    void mutation_fromCsv(String id, String text, String expectedSentences, String expectedIndexes, String type) {
        check(text, expectedSentences, expectedIndexes);
    }

    @Test
    void allCsvInputs_satisfyInvariants() throws IOException {
        int inputs = 0;
        for (String file : FILES) {
            for (List<String> row : rows(file)) {
                String text = unescape(row.get(1));
                List<Sentence> sentences = TextAnalysis.splitSentences(text);
                int previousEnd = 0;
                for (int k = 0; k < sentences.size(); k++) {
                    Sentence s = sentences.get(k);
                    assertThat(s.text()).as(row.get(0)).isNotEmpty();
                    assertThat(s.text()).as(row.get(0)).isEqualTo(s.text().strip());
                    assertThat(s.index()).as(row.get(0)).isEqualTo(k);
                    assertThat(text.substring(s.start(), s.end())).as(row.get(0)).isEqualTo(s.text());
                    assertThat(s.start()).as(row.get(0)).isGreaterThanOrEqualTo(previousEnd);
                    previousEnd = s.end();
                }
                inputs++;
            }
        }
        // 22 dòng ban đầu; thêm dòng CSV mới không phải sửa Java (AT-WR-6)
        assertThat(inputs).isGreaterThanOrEqualTo(22);
    }

    @Test
    void csvFiles_haveExpectedColumns() throws IOException {
        Set<String> ids = new HashSet<>();
        for (String file : FILES) {
            assertThat(lines(file).get(0)).as(file).isEqualTo(HEADER);
            for (List<String> row : rows(file)) {
                assertThat(row).as(file + " " + row).hasSize(5);
                assertThat(ids.add(row.get(0))).as("duplicate id " + row.get(0)).isTrue();
                assertThat(row.get(4)).as(row.get(0)).isIn("N", "A", "B");
            }
        }
    }

    private static void check(String text, String expectedSentences, String expectedIndexes) {
        List<Sentence> actual = TextAnalysis.splitSentences(unescape(text));
        assertThat(actual.stream().map(Sentence::text).toList()).isEqualTo(split(expectedSentences));
        assertThat(actual.stream().map(s -> String.valueOf(s.index())).toList()).isEqualTo(split(expectedIndexes));
    }

    private static List<String> split(String value) {
        return value == null || value.isEmpty() ? List.of() : Arrays.asList(value.split("\\|"));
    }

    private static String unescape(String text) {
        return text == null ? null : text.replace("\\n", "\n").replace("\\t", "\t");
    }

    private static List<String> lines(String file) throws IOException {
        try (InputStream in = TextAnalysisCsvTest.class.getResourceAsStream(DIR + file)) {
            assertThat(in).as(file).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()).toList();
        }
    }

    /** Dòng dữ liệu (bỏ header), tách cột theo dấu phẩy ngoài cặp nháy kép. */
    private static List<List<String>> rows(String file) throws IOException {
        List<List<String>> result = new ArrayList<>();
        for (String line : lines(file).subList(1, lines(file).size())) {
            List<String> cols = new ArrayList<>();
            StringBuilder cur = new StringBuilder();
            boolean quoted = false;
            for (char c : line.toCharArray()) {
                if (c == '"') {
                    quoted = !quoted;
                } else if (c == ',' && !quoted) {
                    cols.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
            cols.add(cur.toString());
            result.add(cols);
        }
        return result;
    }
}
