package com.pela.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.support.LearningContentFixture;
import com.pela.support.PostgresIntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Lab 1, Wave 2: TC-ONB-03, 04, 05, 09, 10, 13, 14, 16 qua API với bảng xếp cấp thật (V16). Số câu của đề bằng số từ
 * đang phát hành ở cấp được kiểm (10-15), nên mỗi test chỉ để một Topic có đúng số từ cần và trả lại như cũ khi xong.
 */
@AutoConfigureMockMvc
class PlacementWave2IT extends PostgresIntegrationTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<String> LEVELS = List.of("A1", "A2", "B1", "B2", "C1", "C2");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private final List<UUID> hidden = new ArrayList<>();
    private final List<UUID> created = new ArrayList<>();
    private UUID userId;

    @AfterEach
    void restoreContent() {
        created.forEach(t -> jdbc.update("UPDATE topic SET status = 'draft' WHERE topic_id = ?", t));
        hidden.forEach(t -> jdbc.update("UPDATE topic SET status = 'published' WHERE topic_id = ?", t));
    }

    /** Learner mới trả lời khảo sát ở {@code oriented}; cấp ngay dưới có đúng {@code words} từ. */
    private void orientedWithPool(String oriented, int words) throws Exception {
        String tested = LEVELS.get(LEVELS.indexOf(oriented) - 1);
        List<UUID> published = jdbc.queryForList(
                "SELECT topic_id FROM topic WHERE cefr_level = ? AND status = 'published'", UUID.class, tested);
        published.forEach(t -> jdbc.update("UPDATE topic SET status = 'draft' WHERE topic_id = ?", t));
        hidden.addAll(published);
        created.add(LearningContentFixture.publishedTopic(jdbc, tested, words));

        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email) VALUES (?, ?)", userId, "plc2-" + userId + "@example.test");
        jdbc.update("UPDATE users SET status = 'active' WHERE user_id = ?", userId);
        mvc.perform(as(post("/v1/onboarding/survey")).contentType(MediaType.APPLICATION_JSON).content("""
                {"occupation":"working","learningGoals":["travel"],"interests":[],"dailyGoalMinutes":10,
                 "selfAssessedLevel":"%s"}
                """.formatted(oriented))).andExpect(status().isOk())
                .andExpect(jsonPath("$.orientedLevel").value(oriented))
                .andExpect(jsonPath("$.nextStep").value("placement"));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder r) {
        return r.with(jwt().jwt(j -> j.subject(userId.toString())));
    }

    private JsonNode start() throws Exception {
        return JSON.readTree(mvc.perform(as(post("/v1/placement-test/start"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private JsonNode storedQuestions(UUID attempt) throws Exception {
        return JSON.readTree(jdbc.queryForObject(
                "SELECT questions::text FROM placement_test_attempt WHERE attempt_id = ?", String.class, attempt));
    }

    /** Đúng {@code correct} câu đầu, sai các câu còn lại; {@code extra} là các trường thừa client tự thêm. */
    private ResultActions submit(UUID attempt, int correct, String extra) throws Exception {
        StringBuilder sb = new StringBuilder("{" + extra + "\"answers\":[");
        int i = 0;
        for (JsonNode q : storedQuestions(attempt)) {
            sb.append(i == 0 ? "" : ",").append("{\"answerId\":\"").append(UUID.randomUUID())
                    .append("\",\"questionId\":\"").append(q.get("questionId").asText()).append("\",\"answer\":")
                    .append(JSON.writeValueAsString(i < correct ? q.get("correctAnswer").asText() : "zzz-wrong"))
                    .append("}");
            i++;
        }
        return mvc.perform(as(post("/v1/placement-test/" + attempt + "/submit"))
                .contentType(MediaType.APPLICATION_JSON).content(sb.append("]}").toString()));
    }

    private UUID attempt(int expectedQuestions) throws Exception {
        JsonNode started = start();
        assertThat(started.get("questions").size()).isEqualTo(expectedQuestions);
        return UUID.fromString(started.get("attemptId").asText());
    }

    /** Các cấp dưới {@code placed} completed, {@code placed} mở khoá, cấp trên còn khoá; Roadmap đang ở {@code placed}. */
    private void assertPlacedAt(String placed) throws Exception {
        List<String> expected = LEVELS.stream().map(l -> l + ":" + (LEVELS.indexOf(l) < LEVELS.indexOf(placed)
                ? "completed" : l.equals(placed) ? "unlocked" : "locked")).toList();
        assertThat(jdbc.queryForList("SELECT cefr_level || ':' || status FROM level_progress WHERE user_id = ? "
                + "ORDER BY cefr_level", String.class, userId)).isEqualTo(expected);
        mvc.perform(as(get("/v1/roadmap"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentLevel").value(placed));
    }

    @Test
    @DisplayName("TC-ONB-03 định hướng B2: đề 10-15 câu, tất cả từ vựng B1")
    void b2OrientationIsTestedOnB1Vocabulary() throws Exception {
        orientedWithPool("B2", 20);

        JsonNode started = start();

        assertThat(started.get("testedLevel").asText()).isEqualTo("B1");
        assertThat(started.get("questions").size()).isBetween(10, 15);
        for (JsonNode q : storedQuestions(UUID.fromString(started.get("attemptId").asText()))) {
            assertThat(jdbc.queryForObject("SELECT cefr_level FROM vocabulary WHERE vocab_id = ?", String.class,
                    UUID.fromString(q.get("vocabId").asText()))).isEqualTo("B1");
        }
    }

    @ParameterizedTest(name = "{0}: định hướng {1}, {2}/{3} đúng -> đạt")
    @CsvSource({"TC-ONB-04, B2, 12, 15", "TC-ONB-16, A2, 8, 10", "TC-ONB-16, B1, 12, 15", "TC-ONB-16, C1, 12, 15"})
    void exactly80PercentPasses(String testCase, String oriented, int correct, int total) throws Exception {
        orientedWithPool(oriented, total);

        submit(attempt(total), correct, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(true))
                .andExpect(jsonPath("$.score").value(80))
                .andExpect(jsonPath("$.placedLevel").value(oriented));

        assertPlacedAt(oriented);
    }

    @ParameterizedTest(name = "{0}: định hướng {1}, {2}/{3} đúng -> {4}")
    @CsvSource({"TC-ONB-05, B2, 11, 14, A2", "TC-ONB-05, B2, 6, 15, A2", "TC-ONB-05, B2, 5, 13, A1",
        "TC-ONB-13, C1, 8, 15, A2", "TC-ONB-13, C1, 7, 13, A2"})
    void failingScoresUseTheTierTable(String testCase, String oriented, int correct, int total, String placed)
            throws Exception {
        orientedWithPool(oriented, total);

        submit(attempt(total), correct, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.passed").value(false))
                .andExpect(jsonPath("$.placedLevel").value(placed));

        assertPlacedAt(placed);
    }

    @Test
    @DisplayName("TC-ONB-09 (API) chỉ một lượt: mở lượt mới bị 409; gửi lại bài không đổi kết quả")
    void placementCanBeTakenOnlyOnce() throws Exception {
        orientedWithPool("B2", 15);
        UUID attempt = attempt(15);
        submit(attempt, 12, "").andExpect(jsonPath("$.placedLevel").value("B2"));

        mvc.perform(as(post("/v1/placement-test/start"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PLACEMENT_ALREADY_TAKEN"));
        // OpenAPI submitPlacementTest: gửi lại sau khi đã chấm trả đúng kết quả cũ (200, không phải lỗi)
        submit(attempt, 0, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.correctCount").value(12)).andExpect(jsonPath("$.placedLevel").value("B2"));

        assertPlacedAt("B2");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM placement_test_attempt WHERE user_id = ?", Integer.class,
                userId)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-ONB-10 'Bắt đầu từ đầu': xếp A1, không có lượt thi nào")
    void startFromTheBeginningPlacesAtA1WithoutATest() throws Exception {
        orientedWithPool("B2", 15);

        mvc.perform(as(post("/v1/placement-test/start-from-beginning"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.cefrLevel").value("A1"));

        assertPlacedAt("A1");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM placement_test_attempt WHERE user_id = ?", Integer.class,
                userId)).isZero();
    }

    @Test
    @DisplayName("TC-ONB-14 server tự chấm: 6/15 -> A2 dù client khai score = 100")
    void claimedScoreIsIgnored() throws Exception {
        orientedWithPool("B2", 15);

        submit(attempt(15), 6, "\"score\":100,\"passed\":true,\"correctCount\":15,").andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(40))
                .andExpect(jsonPath("$.correctCount").value(6))
                .andExpect(jsonPath("$.passed").value(false))
                .andExpect(jsonPath("$.placedLevel").value("A2"));

        assertPlacedAt("A2");
    }
}
