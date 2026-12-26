package com.pela.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pela.rag.application.port.in.ExpireRagCacheUseCase;
import com.pela.rag.application.usecase.GeneratedPromptResponse;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.AiCallException.Kind;
import com.pela.shared.application.port.out.ContentFilterPort;
import com.pela.shared.application.port.out.ContentFilterPort.ContentCheck;
import com.pela.shared.application.port.out.EmbeddingPort;
import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
import com.pela.shared.application.port.out.LlmPort;
import com.pela.shared.application.port.out.LlmPort.LlmResult;
import com.pela.support.PostgresIntegrationTest;
import com.pela.writing.application.port.in.WritingPromptUseCase;
import com.pela.writing.application.port.in.WritingPromptUseCase.PromptChoice;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Lab 1, Wave 2: TC-RAG-01..05, 07..15 và TC-AI-03 (UC-24, bảng quyết định R1-R6) trên pgvector thật, ngưỡng lấy từ system_setting.
 * LLM, embedding và bộ lọc nội dung là stub, không gọi Gemini. Vector được dựng để có đúng độ tương đồng cần kiểm; ở biên
 * "bằng ngưỡng" cộng thêm {@link #EPS} vì pgvector lưu float4 nên không biểu diễn đúng tuyệt đối 0.92/0.65/0.95 (so sánh
 * bằng đúng ngưỡng ở mức số thực có trong RagDecisionPolicyTest).
 */
@AutoConfigureMockMvc
class RagWave2IT extends PostgresIntegrationTest {

    private static final int DIMS = 768;
    private static final double EPS = 1e-6;
    private static final Random NOISE = new Random(20261226);
    private static final double[] QUERY = random();
    private static final String AI_TEXT = "Write an email to a hotel about a booking.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    WritingPromptUseCase prompts;

    @Autowired
    ExpireRagCacheUseCase expire;

    @MockitoBean(answers = org.mockito.Answers.CALLS_REAL_METHODS)
    EmbeddingPort embedding;

    @MockitoBean
    LlmPort llm;

    @MockitoBean
    ContentFilterPort filter;

    private String topic;
    private UUID admin;
    private UUID learner;

    @BeforeEach
    void setUp() {
        topic = "RagW2-" + UUID.randomUUID();
        admin = user("admin");
        learner = user("learner");
        when(filter.check(anyString())).thenReturn(new ContentCheck(true, List.of()));
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_QUERY))).thenReturn(floats(QUERY));
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_DOCUMENT))).thenReturn(at(QUERY, 0));
        llmReturns();
    }

    // ------------------------------------------------------------------ cache

    @Test
    @DisplayName("TC-RAG-01 cache hit ở 0.92, đã phát cho learner này 15 ngày trước")
    void cacheHitAtTheThreshold() {
        UUID entry = cacheEntry(0.92 + EPS, "email");
        served(entry, 15);

        PromptChoice choice = request(null);

        assertThat(choice.cacheHit()).isTrue();
        assertThat(choice.ragCacheId()).isEqualTo(entry);
        assertThat(choice.promptText()).isEqualTo("Cached prompt");
        verifyLlmCalls(0);
        assertThat(lastLog()).containsEntry("outcome", "cache_hit").containsEntry("reason", null);
    }

    @Test
    @DisplayName("TC-RAG-02 không hit ở 0.919: chạy truy hồi rồi sinh đề")
    void noCacheHitJustBelowTheThreshold() {
        cacheEntry(0.919, "email");
        bankPrompt("Bank", 0.8);

        PromptChoice choice = request(null);

        assertThat(choice.cacheHit()).isFalse();
        verifyLlmCalls(1);
        assertThat(lastLog()).containsEntry("outcome", "generated");
        assertThat(top1()).isEqualByComparingTo("0.8000");
    }

    @Test
    @DisplayName("TC-RAG-03 đã phát 13 ngày trước, hoặc khác dạng bài: không hit")
    void recentlyServedOrOtherTaskTypeIsNotReused() {
        bankPrompt("Bank", 0.8);
        served(cacheEntry(0.99, "email"), 13);
        assertThat(request(null).cacheHit()).isFalse();

        // Learner khác chưa nhận đề nào nhưng xin dạng paragraph: hai đề đang có trong cache đều là email
        learner = user("learner");
        assertThat(request("paragraph").cacheHit()).isFalse();
        assertThat(jdbc.queryForList("SELECT DISTINCT outcome FROM rag_generation_log WHERE topic = ?", String.class,
                topic)).doesNotContain("cache_hit");
    }

    @Test
    @DisplayName("TC-RAG-04 đề cache tạo 30 ngày trước: hết hạn, không hit, vẫn còn trong bảng")
    void entryOlderThanItsTtlIsNotEligibleButIsKept() {
        bankPrompt("Bank", 0.8);
        UUID entry = cacheEntry(0.99, "email");
        jdbc.update("UPDATE rag_question_cache SET created_at = now() - interval '30 days', expires_at = now() "
                + "WHERE cache_id = ?", entry);

        assertThat(request(null).cacheHit()).isFalse();

        expire.expireDue();
        assertThat(cacheStatus(entry)).isEqualTo("expired");
    }

    @Test
    @DisplayName("TC-RAG-14 Admin ngừng dùng đề kho: đề cache sinh từ nó hết hạn ngay, không hit")
    void retiringTheCuratedPromptExpiresItsCacheEntries() throws Exception {
        UUID source = bankPrompt("Source", 0.9);
        bankPrompt("Other", 0.8);
        UUID entry = request(null).ragCacheId();
        assertThat(cacheStatus(entry)).isEqualTo("active");

        mvc.perform(post("/v1/admin/question-bank/" + source + "/retire")
                .with(jwt().jwt(j -> j.subject(admin.toString())))).andExpect(status().isOk());

        assertThat(cacheStatus(entry)).isEqualTo("expired");
        learner = user("learner");
        assertThat(request(null).cacheHit()).isFalse();
    }

    // ------------------------------------------------------------------ truy hồi, sinh đề, dự phòng

    @Test
    @DisplayName("TC-RAG-05 A: Top-1 = 0.65 thì gọi LLM")
    void llmIsCalledAtTheRetrievalThreshold() {
        bankPrompt("Bank", 0.65 + EPS);

        assertThat(request(null).promptSource()).isEqualTo("ai_generated");
        verifyLlmCalls(1);
    }

    @Test
    @DisplayName("TC-RAG-05 B: Top-1 = 0.649 thì phát đề kho, không gọi LLM")
    void curatedFallbackBelowTheRetrievalThreshold() {
        UUID bank = bankPrompt("Bank", 0.649);

        assertFallback(request(null), bank, "BELOW_THRESHOLD");
        verifyLlmCalls(0);
        assertThat(top1()).isEqualByComparingTo("0.6490");
    }

    @Test
    @DisplayName("TC-RAG-07 JSON sai, quá hạn, không đủ ngân sách: đề kho kèm đúng lý do")
    void llmFailuresFallBackWithTheMatchingReason() {
        UUID bank = bankPrompt("Bank", 0.8);

        llmThrows(Kind.INVALID_JSON);
        assertFallback(request(null), bank, "INVALID_JSON");
        llmThrows(Kind.TIMEOUT);
        assertFallback(request(null), bank, "TIMEOUT");

        // Ngân sách 4000 ms, cần tối thiểu 2000 ms cho LLM: embedding mất 2200 ms thì không còn đủ
        clearInvocations(llm);
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_QUERY))).thenAnswer(call -> {
            Thread.sleep(2200);
            return floats(QUERY);
        });
        assertFallback(request(null), bank, "BUDGET_EXHAUSTED");
        verifyLlmCalls(0);
    }

    @Test
    @DisplayName("TC-RAG-08 gần trùng đề kho: 0.95 bị loại (ghi INVALID_OUTPUT), 0.949 được nhận")
    void nearCopyOfABankPromptIsRejectedAtTheLimit() {
        double[] bankVector = mix(QUERY, 0.8);
        UUID bank = bankPrompt("Bank", bankVector);

        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_DOCUMENT))).thenReturn(at(bankVector, 0.95 + EPS));
        assertFallback(request(null), bank, "INVALID_OUTPUT");

        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_DOCUMENT))).thenReturn(at(bankVector, 0.949));
        assertThat(request(null).promptSource()).isEqualTo("ai_generated");
    }

    @Test
    @DisplayName("TC-RAG-09 bộ lọc nội dung chặn đề sinh ra: phát đề kho")
    void filteredOutputFallsBack() {
        UUID bank = bankPrompt("Bank", 0.8);
        when(filter.check(AI_TEXT)).thenReturn(new ContentCheck(false, List.of("x")));

        assertFallback(request(null), bank, "FILTERED");
        assertThat(count("SELECT count(*) FROM rag_question_cache WHERE topic = ?", topic)).isZero();
    }

    @Test
    @DisplayName("TC-RAG-10 đề hợp lệ được trả về, lưu cache 30 ngày, không vào kho đề")
    void validPromptIsReturnedAndCachedFor30Days() {
        bankPrompt("Bank", 0.8);

        PromptChoice choice = request(null);

        assertThat(choice.promptText()).isEqualTo(AI_TEXT);
        assertThat(choice.taskType()).isEqualTo("email");
        assertThat(choice.minWords()).isEqualTo(50);
        assertThat(choice.maxWords()).isEqualTo(100);
        assertThat(count("""
                SELECT count(*) FROM rag_question_cache WHERE cache_id = ? AND status = 'active'
                AND expires_at BETWEEN created_at + interval '30 days' - interval '1 minute'
                                   AND created_at + interval '30 days' + interval '1 minute'
                """, choice.ragCacheId())).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM question_bank WHERE topic = ?", topic)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-RAG-11 đề dự phòng: đang dùng, đúng topic + level, learner chưa làm")
    void fallbackPromptIsOneTheLearnerHasNotAttempted() {
        attempted(bankPrompt("Done 1", 0.6));
        attempted(bankPrompt("Done 2", 0.5));
        UUID fresh = bankPrompt("Fresh", 0.4);
        jdbc.update("UPDATE question_bank SET status = 'retired', retired_at = now() WHERE question_id = ?",
                bankPrompt("Retired", 0.3));
        jdbc.update("UPDATE question_bank SET cefr_level = 'C1' WHERE question_id = ?", bankPrompt("Other level", 0.3));

        for (int i = 0; i < 5; i++) {
            assertFallback(request(null), fresh, "BELOW_THRESHOLD");
        }
    }

    @Test
    @DisplayName("TC-RAG-12 mỗi yêu cầu một dòng nhật ký: outcome, lý do, Top-1, độ trễ")
    void everyRequestIsLogged() {
        cacheEntry(0.92 + EPS, "email");
        request(null);
        jdbc.update("UPDATE rag_question_cache SET status = 'expired' WHERE topic = ?", topic);
        UUID bank = bankPrompt("Bank", 0.649);
        request(null);
        jdbc.update("UPDATE question_bank SET embedding_vector = ?::vector WHERE question_id = ?",
                literal(at(QUERY, 0.8)), bank);
        llmThrows(Kind.TIMEOUT);
        request(null);

        List<Map<String, Object>> rows = jdbc.queryForList("SELECT outcome, reason, top1_similarity, latency_ms "
                + "FROM rag_generation_log WHERE user_id = ? ORDER BY created_at", learner);

        assertThat(rows).extracting(r -> r.get("outcome")).containsExactly("cache_hit", "fallback", "fallback");
        assertThat(rows).extracting(r -> r.get("reason")).containsExactly(null, "BELOW_THRESHOLD", "TIMEOUT");
        // Cache hit trả lời trước bước truy hồi nên không có Top-1 (chú thích cột trong V10)
        assertThat(rows).extracting(r -> r.get("top1_similarity"))
                .containsExactly(null, new BigDecimal("0.6490"), new BigDecimal("0.8000"));
        assertThat(rows).allSatisfy(r -> assertThat((Integer) r.get("latency_ms")).isNotNegative());
    }

    @Test
    @DisplayName("TC-RAG-13 sau 10 đề AI trong ngày (gồm cache hit), yêu cầu thứ 11 nhận đề kho")
    void eleventhAiPromptOfTheDayIsCurated() {
        UUID bank = bankPrompt("Bank", 0.8);
        cacheEntry(0.99, "email");
        assertThat(request(null).cacheHit()).isTrue();
        for (int i = 2; i <= 10; i++) {
            assertThat(request(null).promptSource()).as("yêu cầu %d", i).isEqualTo("ai_generated");
        }

        assertFallback(request(null), bank, "DAILY_LIMIT");
        verifyLlmCalls(9);
    }

    @Test
    @DisplayName("TC-RAG-13 hiện trạng: đề dự phòng không tính vào hạn mức (khác giả định Q7 của test case)")
    void fallbacksDoNotUseUpTheDailyLimit() {
        bankPrompt("Bank", 0.8);
        llmThrows(Kind.INVALID_JSON);
        for (int i = 1; i <= 10; i++) {
            assertThat(request(null).fallbackReason()).isEqualTo("INVALID_JSON");
        }
        llmReturns();

        assertThat(request(null).promptSource()).isEqualTo("ai_generated");
    }

    @Test
    @DisplayName("TC-RAG-15 truy vấn gồm topic, level và chủ đề yêu thích, kiểu RETRIEVAL_QUERY")
    void queryTextIsBuiltFromTheRequestContext() {
        jdbc.update("UPDATE users SET cefr_level = 'B1' WHERE user_id = ?", learner);
        jdbc.update("INSERT INTO learner_profile (user_id, interests) VALUES (?, ARRAY['food','music'])", learner);
        jdbc.update("UPDATE question_bank SET cefr_level = 'B1' WHERE question_id = ?", bankPrompt("Bank", 0.8));

        request(null);

        verify(embedding).embed("Writing prompt. Topic: " + topic + ". CEFR level: B1. Learner interests: food, music.",
                TaskType.RETRIEVAL_QUERY);
    }

    @Test
    @DisplayName("TC-AI-03 (PER-4) 50 lỗi giả lập, mỗi loại 10: 50/50 nhận đề kho và có nhật ký đúng lý do")
    void everyInjectedFailureServesACuratedPrompt() {
        double[] bankVector = mix(QUERY, 0.8);
        UUID bank = bankPrompt("Bank", bankVector);

        llmThrows(Kind.TIMEOUT);
        failTenTimes(bank, "TIMEOUT");
        llmThrows(Kind.INVALID_JSON);
        failTenTimes(bank, "INVALID_JSON");
        llmReturns();
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_QUERY))).thenReturn(at(bankVector, 0.60));
        failTenTimes(bank, "BELOW_THRESHOLD");
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_QUERY))).thenReturn(floats(QUERY));
        when(filter.check(AI_TEXT)).thenReturn(new ContentCheck(false, List.of("x")));
        failTenTimes(bank, "FILTERED");
        when(filter.check(AI_TEXT)).thenReturn(new ContentCheck(true, List.of()));
        when(embedding.embed(anyString(), eq(TaskType.RETRIEVAL_DOCUMENT))).thenReturn(at(bankVector, 0.97));
        failTenTimes(bank, "INVALID_OUTPUT"); // gần trùng đề kho

        Map<String, Integer> logged = new java.util.HashMap<>();
        jdbc.query("SELECT outcome || ':' || reason AS k, count(*) AS n FROM rag_generation_log WHERE user_id = ? "
                + "GROUP BY 1", rs -> {
            logged.put(rs.getString("k"), rs.getInt("n"));
        }, learner);
        assertThat(logged).isEqualTo(Map.of("fallback:TIMEOUT", 10, "fallback:INVALID_JSON", 10,
                "fallback:BELOW_THRESHOLD", 10, "fallback:FILTERED", 10, "fallback:INVALID_OUTPUT", 10));
    }

    private void failTenTimes(UUID bank, String reason) {
        for (int i = 0; i < 10; i++) {
            assertFallback(request(null), bank, reason);
        }
    }

    // ------------------------------------------------------------------ hỗ trợ

    private PromptChoice request(String taskType) {
        return prompts.generate(learner, topic, taskType);
    }

    private void assertFallback(PromptChoice choice, UUID bankPrompt, String reason) {
        assertThat(choice.promptSource()).isEqualTo("bank");
        assertThat(choice.questionId()).isEqualTo(bankPrompt);
        assertThat(choice.fallbackReason()).isEqualTo(reason);
        assertThat(lastLog()).containsEntry("outcome", "fallback").containsEntry("reason", reason);
    }

    private void llmReturns() {
        org.mockito.Mockito.doReturn(new LlmResult<>(new GeneratedPromptResponse(AI_TEXT, "email", 50, 100), 2,
                "gemini-test")).when(llm).generateJson(anyString(), any(), eq(GeneratedPromptResponse.class), any());
    }

    private void llmThrows(Kind kind) {
        org.mockito.Mockito.doThrow(new AiCallException(kind, "stub")).when(llm)
                .generateJson(anyString(), any(), eq(GeneratedPromptResponse.class), any());
    }

    private void verifyLlmCalls(int n) {
        verify(llm, n == 0 ? never() : times(n)).generateJson(anyString(), any(), eq(GeneratedPromptResponse.class),
                any());
    }

    private Map<String, Object> lastLog() {
        return jdbc.queryForMap("SELECT outcome, reason FROM rag_generation_log WHERE user_id = ? "
                + "ORDER BY created_at DESC LIMIT 1", learner);
    }

    private BigDecimal top1() {
        return jdbc.queryForObject("SELECT top1_similarity FROM rag_generation_log WHERE user_id = ? "
                + "ORDER BY created_at DESC LIMIT 1", BigDecimal.class, learner);
    }

    private int count(String sql, Object arg) {
        return jdbc.queryForObject(sql, Integer.class, arg);
    }

    private String cacheStatus(UUID entry) {
        return jdbc.queryForObject("SELECT status FROM rag_question_cache WHERE cache_id = ?", String.class, entry);
    }

    private UUID user(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email) VALUES (?, ?)", id, "ragw2-" + id + "@example.test");
        jdbc.update("UPDATE users SET role = ?, status = 'active', cefr_level = 'A2' WHERE user_id = ?", role, id);
        return id;
    }

    private UUID bankPrompt(String text, double similarity) {
        return bankPrompt(text, mix(QUERY, similarity));
    }

    private UUID bankPrompt(String text, double[] vector) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO question_bank (question_id, question_text, question_type, question_purpose, payload, topic,
                                           cefr_level, status, embedding_vector, embedding_model, created_by)
                VALUES (?, ?, 'email', 'writing_prompt', '{"min_words":50,"max_words":100}'::jsonb, ?, 'A2', 'active',
                        ?::vector, 'gemini-embedding-001', ?)
                """, id, text, topic, literal(floats(vector)), admin);
        return id;
    }

    private UUID cacheEntry(double similarity, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO rag_question_cache (cache_id, query_embedding, topic, cefr_level,
                                                question_type, generated_question, expires_at)
                VALUES (?, ?::vector, ?, 'A2', ?,
                        '{"prompt_text":"Cached prompt","min_words":50,"max_words":100}'::jsonb,
                        now() + interval '30 days')
                """, id, literal(at(QUERY, similarity)), topic, type);
        return id;
    }

    private void served(UUID entry, int daysAgo) {
        jdbc.update("INSERT INTO rag_cache_serve (cache_id, user_id, served_at) "
                + "VALUES (?, ?, now() - make_interval(days => ?))", entry, learner, daysAgo);
    }

    private void attempted(UUID prompt) {
        jdbc.update("""
                INSERT INTO writing_submission (submission_id, user_id, prompt_question_id, prompt_source, submitted_text,
                                                word_count, grading_status, submitted_at)
                VALUES (gen_random_uuid(), ?, ?, 'bank', 'some text', 25, 'graded', now() - interval '1 day')
                """, learner, prompt);
    }

    /** Vector đơn vị có cosine với {@code base} (đơn vị) đúng bằng {@code similarity}. */
    private static double[] mix(double[] base, double similarity) {
        double[] u = random();
        double dot = 0;
        for (int i = 0; i < DIMS; i++) {
            dot += u[i] * base[i];
        }
        double norm = 0;
        for (int i = 0; i < DIMS; i++) {
            u[i] -= dot * base[i];
            norm += u[i] * u[i];
        }
        double[] out = new double[DIMS];
        for (int i = 0; i < DIMS; i++) {
            out[i] = similarity * base[i] + Math.sqrt(1 - similarity * similarity) * u[i] / Math.sqrt(norm);
        }
        return out;
    }

    private static float[] at(double[] base, double similarity) {
        return floats(mix(base, similarity));
    }

    private static double[] random() {
        double[] v = new double[DIMS];
        double norm = 0;
        for (int i = 0; i < DIMS; i++) {
            v[i] = NOISE.nextGaussian();
            norm += v[i] * v[i];
        }
        for (int i = 0; i < DIMS; i++) {
            v[i] /= Math.sqrt(norm);
        }
        return v;
    }

    private static float[] floats(double[] v) {
        float[] out = new float[DIMS];
        for (int i = 0; i < DIMS; i++) {
            out[i] = (float) v[i];
        }
        return out;
    }

    private static String literal(float[] v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            sb.append(i == 0 ? "" : ",").append(v[i]);
        }
        return sb.append(']').toString();
    }
}
