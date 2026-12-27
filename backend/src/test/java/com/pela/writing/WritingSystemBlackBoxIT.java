package com.pela.writing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.AiCallException.Kind;
import com.pela.shared.application.port.out.LlmPort;
import com.pela.shared.application.port.out.LlmPort.LlmResult;
import com.pela.support.PostgresIntegrationTest;
import com.pela.writing.application.port.in.GradeWritingUseCase;
import com.pela.writing.application.usecase.GradingResponse;
import com.pela.writing.application.usecase.GradingResponse.Criteria;
import com.pela.writing.application.usecase.GradingResponse.Issue;
import com.pela.writing.application.usecase.GradingResponse.VocabCandidate;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Lab 4 (SE113): thực thi các test case hộp đen của Lab 1, sheet TC-WR (TC-WR-03 → TC-WR-14), ở mức hệ thống qua
 * HTTP: request vào {@code /v1/practice/writing/**}, chỉ quan sát response và dữ liệu đã lưu. DB thật (Postgres 17 +
 * pgvector, Testcontainers), cấu hình thật trong {@code system_setting}; chỉ Gemini ({@link LlmPort}) được stub, đúng
 * như cột Procedure của Lab 1 ("Stub Gemini ..."). Job chấm được gọi trực tiếp vì test tắt chấm ngay
 * (pela.writing.grade-immediately=false).
 *
 * <p>TC-WR-01 (danh sách đề) và TC-WR-02 (nháp offline) là test giao diện mobile, không có ở đây: xem System Test
 * Defect Log.
 */
@AutoConfigureMockMvc
class WritingSystemBlackBoxIT extends PostgresIntegrationTest {

    private static final String TEXT = "I goes to school every day. My school is big and I bought a souvenir there. "
            + "I like my school very much because my teachers are kind and my friends are funny.";
    private static final String COMMENT = "Bài viết rõ ý, cần chú ý chia động từ.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    GradeWritingUseCase grading;

    @Autowired
    ObjectMapper json;

    @MockitoBean
    LlmPort llm;

    private UUID learner;

    @BeforeEach
    void setUp() {
        learner = createLearner();
    }

    // ---------------------------------------------------------------- helpers

    private UUID createLearner() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES (?, ?, '{\"full_name\":\"BB Writer\"}')",
                id, "bb-writer-" + id + "@example.test");
        jdbc.update("UPDATE users SET cefr_level = 'B1' WHERE user_id = ?", id);
        return id;
    }

    private static String words(int n) {
        return IntStream.range(0, n).mapToObj(i -> "word").collect(Collectors.joining(" ")) + ".";
    }

    private ResultActions submit(UUID user, UUID submissionId, String source, UUID promptId, String text)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("submissionId", submissionId.toString());
        body.put("promptSource", source);
        if (promptId != null) {
            body.put("promptQuestionId", promptId.toString());
        }
        body.put("text", text);
        return mvc.perform(post("/v1/practice/writing/submissions")
                .with(jwt().jwt(j -> j.subject(user.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions submitFree(UUID user, UUID submissionId, String text) throws Exception {
        return submit(user, submissionId, "freeform", null, text);
    }

    private ResultActions getAs(UUID user, String url) throws Exception {
        return mvc.perform(get(url).with(jwt().jwt(j -> j.subject(user.toString()))));
    }

    private void llmReturns(GradingResponse response) {
        when(llm.generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class), any(Duration.class)))
                .thenReturn(new LlmResult<>(response, 2, "gemini-3.8-flash"));
    }

    private static GradingResponse response(Criteria criteria, List<Issue> issues, List<String> rewrites,
            List<VocabCandidate> words, String comment) {
        return new GradingResponse(criteria, issues, rewrites, words, comment);
    }

    private static Criteria criteriaFor(int total) {
        int base = total / 4;
        int rest = total % 4;
        return new Criteria(base + (rest > 0 ? 1 : 0), base + (rest > 1 ? 1 : 0), base + (rest > 2 ? 1 : 0), base);
    }

    /** Submit TEXT as freeform, grade it, return the id. */
    private UUID submitAndGrade(UUID user) throws Exception {
        UUID id = UUID.randomUUID();
        submitFree(user, id, TEXT).andExpect(status().isAccepted());
        grading.gradeOne(id);
        return id;
    }

    private UUID bankPrompt(int min, int max) {
        UUID admin = createLearner();
        return jdbc.queryForObject("""
                INSERT INTO question_bank (question_text, question_type, question_purpose, payload, topic, cefr_level,
                                           embedding_vector, created_by)
                VALUES ('Describe your favourite place.', 'paragraph', 'writing_prompt',
                        jsonb_build_object('min_words', ?::int, 'max_words', ?::int), 'travel', 'B1',
                        array_fill(0.01::real, ARRAY[768])::vector, ?)
                RETURNING question_id
                """, UUID.class, min, max, admin);
    }

    private UUID catalogueWord(String word, String level) {
        jdbc.update("INSERT INTO vocabulary (word, meaning, cefr_level) VALUES (?, 'nghĩa', ?) ON CONFLICT DO NOTHING",
                word, level);
        return jdbc.queryForObject(
                "SELECT vocab_id FROM vocabulary WHERE lower(word) = lower(?) AND owner_user_id IS NULL", UUID.class, word);
    }

    private LocalDate learnerToday(UUID user) {
        String tz = jdbc.queryForObject("SELECT timezone FROM users WHERE user_id = ?", String.class, user);
        return LocalDate.now(ZoneId.of(tz));
    }

    /** First real entry of the shipped English blocklist (BR-15); not printed in the test name or log. */
    private static String blockedWord() throws Exception {
        try (var in = WritingSystemBlackBoxIT.class.getResourceAsStream("/content-filter/blocklist-en.txt");
                var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).findFirst()
                    .orElseThrow();
        }
    }

    // ---------------------------------------------------------------- TC-WR-03 .. TC-WR-14

    @Test
    @DisplayName("TC-WR-03 free writing 19 / 20 / 300 / 301 words (BVA, MIN 20, MAX 300)")
    void tcWr03FreeformWordLimits() throws Exception {
        for (int n : new int[] {19, 301}) {
            submitFree(learner, UUID.randomUUID(), words(n)).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("WORD_COUNT_OUT_OF_RANGE"))
                    .andExpect(jsonPath("$.error.message").value("Text must have 20-300 words"))
                    .andExpect(jsonPath("$.error.details.wordCount").value(n));
        }
        for (int n : new int[] {20, 300}) {
            submitFree(learner, UUID.randomUUID(), words(n)).andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.status").value("pending"));
        }
    }

    @Test
    @DisplayName("TC-WR-04 bank prompt 80-120 words: 79 / 80 / 120 / 121 (BVA)")
    void tcWr04BankPromptWordLimits() throws Exception {
        UUID prompt = bankPrompt(80, 120);
        for (int n : new int[] {79, 121}) {
            submit(learner, UUID.randomUUID(), "bank", prompt, words(n)).andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("WORD_COUNT_OUT_OF_RANGE"))
                    .andExpect(jsonPath("$.error.message").value("Text must have 80-120 words"));
        }
        for (int n : new int[] {80, 120}) {
            submit(learner, UUID.randomUUID(), "bank", prompt, words(n)).andExpect(status().isAccepted());
        }
    }

    @Test
    @DisplayName("TC-WR-05 valid stubbed grading: four criteria, total, located issues, rewrites, words")
    void tcWr05ValidGradingOutput() throws Exception {
        llmReturns(response(new Criteria(22, 20, 18, 16),
                List.of(new Issue(0, "goes", "go", "grammar", "error", "Chủ ngữ \"I\" đi với động từ nguyên mẫu.")),
                List.of("I go to school every day."),
                List.of(new VocabCandidate("recieve", "receive", "misspelled", "nhận", "B1")), COMMENT));

        UUID id = submitAndGrade(learner);

        int at = TEXT.indexOf("goes");
        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("graded"))
                .andExpect(jsonPath("$.criteria.task_achievement").value(22))
                .andExpect(jsonPath("$.criteria.coherence").value(20))
                .andExpect(jsonPath("$.criteria.vocabulary").value(18))
                .andExpect(jsonPath("$.criteria.grammar").value(16))
                .andExpect(jsonPath("$.score").value(76))
                .andExpect(jsonPath("$.issues[0].category").value("grammar"))
                .andExpect(jsonPath("$.issues[0].suggestion").value("go"))
                .andExpect(jsonPath("$.issues[0].explanationVi").isNotEmpty())
                .andExpect(jsonPath("$.issues[0].startOffset").value(at))
                .andExpect(jsonPath("$.issues[0].endOffset").value(at + 4))
                .andExpect(jsonPath("$.rewrites[0]").value("I go to school every day."))
                .andExpect(jsonPath("$.vocabSuggestions[0].word").value("receive"));
    }

    @Test
    @DisplayName("TC-WR-06 unlocated issue dropped, style shown as suggestion, total from criteria only")
    void tcWr06UnlocatedIssueAndStyleSuggestion() throws Exception {
        llmReturns(response(new Criteria(20, 20, 20, 20),
                List.of(new Issue(0, "flying elephant", "x", "grammar", "error", "Không có trong bài."),
                        new Issue(2, "very much", "a lot", "style", "error", "Cách nói tự nhiên hơn.")),
                List.of(), List.of(), COMMENT));

        UUID id = submitAndGrade(learner);

        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].original").value("very much"))
                .andExpect(jsonPath("$.issues[0].severity").value("suggestion"))
                .andExpect(jsonPath("$.score").value(80));
    }

    @Test
    @DisplayName("TC-WR-07 totals 19..90 map to 0..5 stars; score shown as the total")
    void tcWr07StarsPerTotal() throws Exception {
        int[] totals = {19, 20, 39, 40, 59, 60, 74, 75, 89, 90};
        int[] stars = {0, 1, 1, 2, 2, 3, 3, 4, 4, 5};
        for (int i = 0; i < totals.length; i++) {
            UUID user = createLearner(); // một learner mỗi dòng: không đụng quota 5 bài/ngày
            llmReturns(response(criteriaFor(totals[i]), List.of(), List.of(), List.of(), COMMENT));
            UUID id = submitAndGrade(user);
            getAs(user, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                    .andExpect(jsonPath("$.score").value(totals[i]))
                    .andExpect(jsonPath("$.starsEarned").value(stars[i]));
        }
    }

    @Test
    @DisplayName("TC-WR-08 first AI call times out, one retry succeeds, timeout = ai.grading_timeout_ms")
    void tcWr08TimeoutThenRetrySucceeds() throws Exception {
        when(llm.generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class), any(Duration.class)))
                .thenThrow(new AiCallException(Kind.TIMEOUT, "timeout"))
                .thenReturn(new LlmResult<>(response(new Criteria(20, 20, 20, 20), List.of(), List.of(), List.of(),
                        COMMENT), 2, "gemini-3.8-flash"));

        UUID id = submitAndGrade(learner);

        verify(llm, times(2)).generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class),
                eq(Duration.ofMillis(20000)));
        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("graded"))
                .andExpect(jsonPath("$.score").value(80));
    }

    @Test
    @DisplayName("TC-WR-09 timeout then invalid JSON: queued for retry after 5 minutes, no result yet")
    void tcWr09BothCallsFailQueueRetry() throws Exception {
        when(llm.generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class), any(Duration.class)))
                .thenThrow(new AiCallException(Kind.TIMEOUT, "timeout"))
                .thenThrow(new AiCallException(Kind.INVALID_JSON, "invalid json"));

        Instant before = Instant.now();
        UUID id = submitAndGrade(learner);

        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("retry_queued"))
                .andExpect(jsonPath("$.score").doesNotExist())
                .andExpect(jsonPath("$.issues.length()").value(0));
        Instant next = jdbc.queryForObject("SELECT next_retry_at FROM writing_submission WHERE submission_id = ?",
                java.sql.Timestamp.class, id).toInstant();
        assertThat(next).isBetween(before.plus(Duration.ofMinutes(5)).minusSeconds(5),
                Instant.now().plus(Duration.ofMinutes(5)).plusSeconds(5));
    }

    @Test
    @DisplayName("TC-WR-10 five successful gradings, the 6th is kept as draft with WRITING_QUOTA_EXCEEDED")
    void tcWr10DailyQuota() throws Exception {
        llmReturns(response(new Criteria(15, 15, 15, 15), List.of(), List.of(), List.of(), COMMENT));
        for (int i = 0; i < 5; i++) {
            submitAndGrade(learner);
        }
        UUID sixth = UUID.randomUUID();

        submitFree(learner, sixth, TEXT).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("WRITING_QUOTA_EXCEEDED"))
                .andExpect(jsonPath("$.error.message").value("Daily grading quota is used up"))
                .andExpect(jsonPath("$.error.details.status").value("draft"));

        verify(llm, times(5)).generateJson(any(), anyMap(), any(), any());
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT grading_status, submitted_text FROM writing_submission WHERE submission_id = ?", sixth);
        assertThat(row).containsEntry("grading_status", "draft").containsEntry("submitted_text", TEXT);
    }

    @Test
    @DisplayName("TC-WR-11 catalogue word auto-added for today; other word suggested, added as private word on tap")
    void tcWr11CatalogueAndSuggestedWords() throws Exception {
        UUID souvenir = catalogueWord("souvenir", "A2");
        llmReturns(response(new Criteria(20, 20, 20, 20), List.of(), List.of(),
                List.of(new VocabCandidate("sovenir", "souvenir", "misspelled", "quà lưu niệm", "A2"),
                        new VocabCandidate("recieve", "receive", "misspelled", "nhận", "B1")), COMMENT));

        UUID id = submitAndGrade(learner);

        assertThat(jdbc.queryForObject("""
                SELECT next_review_date FROM review_card WHERE user_id = ? AND vocab_id = ? AND in_pool
                """, LocalDate.class, learner, souvenir)).isEqualTo(learnerToday(learner));
        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.vocabSuggestions[?(@.word=='souvenir')].status").value("auto_added"))
                .andExpect(jsonPath("$.vocabSuggestions[?(@.word=='receive')].status").value("suggested"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM review_card c JOIN vocabulary v ON v.vocab_id = c.vocab_id
                WHERE c.user_id = ? AND v.word = 'receive'""", Integer.class, learner)).isZero();

        String suggestion = jdbc.queryForObject(
                "SELECT suggestion_id::text FROM writing_vocab_suggestion WHERE submission_id = ? AND word = 'receive'",
                String.class, id);
        mvc.perform(post("/v1/practice/writing/vocab-suggestions/" + suggestion + "/add")
                        .with(jwt().jwt(j -> j.subject(learner.toString()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("added"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM review_card c JOIN vocabulary v ON v.vocab_id = c.vocab_id
                WHERE c.user_id = ? AND v.word = 'receive' AND v.owner_user_id = ? AND c.in_pool""",
                Integer.class, learner, learner)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-WR-12 function word, proper noun, too-hard word, word in pool are excluded; eligible word kept")
    void tcWr12WordSelection() throws Exception {
        UUID harbour = catalogueWord("harbour", "A2");
        jdbc.update("INSERT INTO review_card (user_id, vocab_id, in_pool) VALUES (?, ?, true)", learner, harbour);
        llmReturns(response(new Criteria(20, 20, 20, 20), List.of(), List.of(), List.of(
                new VocabCandidate("teh", "the", "misspelled", "mạo từ", "A1"),
                new VocabCandidate("londen", "London", "misspelled", "Luân Đôn", "A1"),
                new VocabCandidate("rezilient", "resilient", "misspelled", "kiên cường", "C1"),
                new VocabCandidate("harbur", "harbour", "misspelled", "bến cảng", "A2"),
                new VocabCandidate("recieve", "receive", "misspelled", "nhận", "B1")), COMMENT));

        UUID id = submitAndGrade(learner);

        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.vocabSuggestions.length()").value(1))
                .andExpect(jsonPath("$.vocabSuggestions[0].word").value("receive"));
    }

    @Test
    @DisplayName("TC-WR-12 (max) five eligible words: at most writing.vocab_suggestions_max = 3 suggested")
    void tcWr12AtMostThreeWords() throws Exception {
        llmReturns(response(new Criteria(20, 20, 20, 20), List.of(), List.of(), List.of(
                new VocabCandidate("recieve", "receive", "misspelled", "nhận", "B1"),
                new VocabCandidate("beleive", "believe", "misspelled", "tin", "A2"),
                new VocabCandidate("freind", "friend", "misspelled", "bạn", "A1"),
                new VocabCandidate("wierd", "weird", "misspelled", "kỳ lạ", "B1"),
                new VocabCandidate("tommorow", "tomorrow", "misspelled", "ngày mai", "A1")), COMMENT));

        UUID id = submitAndGrade(learner);

        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.vocabSuggestions.length()").value(3));
    }

    @Test
    @DisplayName("TC-WR-13 profane AI feedback is hidden: comment null + comment_filtered, issue/rewrite removed")
    void tcWr13ContentFilter() throws Exception {
        String bad = blockedWord();
        llmReturns(response(new Criteria(20, 20, 20, 20),
                List.of(new Issue(0, "goes", "go " + bad, "grammar", "error", "Sai chia động từ."),
                        new Issue(0, "every day", "each day", "word_choice", "error", "Cách khác.")),
                List.of("I go to school every day " + bad + ".", "I go to school every day."),
                List.of(), "Comment " + bad));

        UUID id = submitAndGrade(learner);

        getAs(learner, "/v1/practice/writing/submissions/" + id).andExpect(status().isOk())
                .andExpect(jsonPath("$.comment").doesNotExist())
                .andExpect(jsonPath("$.issues.length()").value(1))
                .andExpect(jsonPath("$.issues[0].original").value("every day"))
                .andExpect(jsonPath("$.rewrites.length()").value(1))
                .andExpect(jsonPath("$.rewrites[0]").value("I go to school every day."));
        assertThat(jdbc.queryForObject(
                "SELECT (ai_feedback->>'comment_filtered')::boolean FROM writing_submission WHERE submission_id = ?",
                Boolean.class, id)).isTrue();
    }

    @Test
    @DisplayName("TC-WR-14 history after 6 graded submissions: 6 items, score trend, top 3 issue categories")
    void tcWr14History() throws Exception {
        // 6 bài trên nhiều ngày (quota 5 bài/ngày): sau khi chấm, lùi submitted_at/graded_at của bài về hôm trước
        String[] categories = {"grammar", "grammar", "grammar", "spelling", "spelling", "word_choice"};
        for (int i = 0; i < 6; i++) {
            llmReturns(response(criteriaFor(40 + i * 5),
                    List.of(new Issue(0, "goes", "go", categories[i], "error", "Giải thích.")),
                    List.of(), List.of(), COMMENT));
            UUID id = submitAndGrade(learner);
            jdbc.update("""
                    UPDATE writing_submission SET submitted_at = submitted_at - make_interval(days => ?),
                                                  graded_at = graded_at - make_interval(days => ?)
                    WHERE submission_id = ?""", 6 - i, 6 - i, id);
        }

        getAs(learner, "/v1/practice/writing/submissions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.scoreTrend.length()").value(6))
                .andExpect(jsonPath("$.topIssueCategories.length()").value(3))
                .andExpect(jsonPath("$.topIssueCategories[0].category").value("grammar"));
    }
}
