package com.pela.writing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pela.shared.application.port.out.LlmPort;
import com.pela.shared.application.port.out.LlmPort.LlmResult;
import com.pela.support.PostgresIntegrationTest;
import com.pela.writing.application.port.in.GradeWritingUseCase;
import com.pela.writing.application.usecase.GradingResponse;
import com.pela.writing.application.usecase.GradingResponse.Criteria;
import com.pela.writing.application.usecase.GradingResponse.VocabCandidate;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * AT-WR-04 và AT-WR-05 (Lab 3): lịch sử bài chấm (TC-WR-14) và thêm từ gợi ý vào ôn tập (TC-WR-11).
 * Chạy với Postgres thật qua Testcontainers; chỉ LLM được mock. Cùng khung với WritingIT.
 */
@AutoConfigureMockMvc
class WritingHistoryVocabIT extends PostgresIntegrationTest {

    private static final String TEXT = "I goes to school every day. My school is big and I bought a souvenir there. "
            + "I like my school very much because my teachers are kind and my friends are funny.";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    GradeWritingUseCase grading;

    @MockitoBean
    LlmPort llm;

    private UUID learner;

    @BeforeEach
    void setUp() {
        learner = createLearner();
    }

    private UUID createLearner() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email, raw_user_meta_data) VALUES (?, ?, '{\"full_name\":\"IT Writer\"}')",
                id, "writer-" + id + "@example.test");
        jdbc.update("UPDATE users SET cefr_level = 'B1' WHERE user_id = ?", id);
        return id;
    }

    private ResultActions submit(UUID user, UUID submissionId, String text) throws Exception {
        return mvc.perform(post("/v1/practice/writing/submissions")
                .with(jwt().jwt(j -> j.subject(user.toString())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"submissionId\":\"" + submissionId + "\",\"promptSource\":\"freeform\",\"text\":\"" + text + "\"}"));
    }

    private ResultActions getAs(UUID user, String url) throws Exception {
        return mvc.perform(get(url).with(jwt().jwt(j -> j.subject(user.toString()))));
    }

    private ResultActions addWordAs(UUID user, UUID suggestionId) throws Exception {
        return mvc.perform(post("/v1/practice/writing/vocab-suggestions/" + suggestionId + "/add")
                .with(jwt().jwt(j -> j.subject(user.toString()))));
    }

    @Test
    void historyListsSixGradedSubmissionsWithScoreTrend() throws Exception {
        for (int i = 0; i < 6; i++) {
            jdbc.update("""
                    INSERT INTO writing_submission (user_id, prompt_source, submitted_text, word_count, grading_status,
                                                    score, submitted_at, graded_at)
                    VALUES (?, 'freeform', 'x', 25, 'graded', ?, now() - interval '%d hours', now())
                    """.formatted(i), learner, 40 + i * 5);
        }

        getAs(learner, "/v1/practice/writing/submissions").andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(6))
                .andExpect(jsonPath("$.scoreTrend.length()").value(6));
    }

    @Test
    void suggestedWordIsAddedOnlyByItsOwnerAndAddingAgainIsIdempotent() throws Exception {
        when(llm.generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class), any(Duration.class)))
                .thenReturn(new LlmResult<>(new GradingResponse(new Criteria(22, 20, 18, 16), List.of(), List.of(),
                        List.of(new VocabCandidate("advices", "advice", "wrong_form", "lời khuyên", "A2")), "Ok."),
                        2, "m"));
        UUID submissionId = UUID.randomUUID();
        submit(learner, submissionId, TEXT).andExpect(status().isAccepted());
        grading.gradeOne(submissionId);

        UUID suggestionId = jdbc.queryForObject(
                "SELECT suggestion_id FROM writing_vocab_suggestion WHERE submission_id = ? AND word = 'advice'",
                UUID.class, submissionId);
        UUID other = createLearner();

        addWordAs(other, suggestionId).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("SUGGESTION_NOT_FOUND"));

        addWordAs(learner, suggestionId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("added"));
        addWordAs(learner, suggestionId).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("added"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM review_card WHERE user_id = ?", Integer.class, learner)).isEqualTo(1);
    }
}
