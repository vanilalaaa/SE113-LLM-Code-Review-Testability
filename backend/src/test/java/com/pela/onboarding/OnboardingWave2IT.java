package com.pela.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.onboarding.application.port.in.SurveyMappingAdminUseCase;
import com.pela.onboarding.application.port.in.SurveyMappingAdminUseCase.RuleInput;
import com.pela.support.LearningContentFixture;
import com.pela.support.MutableClock;
import com.pela.support.PostgresIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Lab 1, Wave 2: TC-ONB-01, 02, 12, 15 ở mức API với DB thật. Đồng hồ cố định (Thứ Năm 03/12/2026 giờ VN). */
@AutoConfigureMockMvc
@Import(OnboardingWave2IT.FixedClock.class)
class OnboardingWave2IT extends PostgresIntegrationTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final Instant THURSDAY = Instant.parse("2026-12-03T03:00:00Z");
    static final List<String> LEVELS = List.of("A1", "A2", "B1", "B2", "C1", "C2");
    static boolean contentReady;

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        MutableClock onboardingWave2Clock() {
            return new MutableClock(THURSDAY);
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @Autowired
    SurveyMappingAdminUseCase mapping;

    @BeforeEach
    void setUp() {
        synchronized (OnboardingWave2IT.class) {
            if (!contentReady) {
                LearningContentFixture.publishedTopic(jdbc, "A1", 20);
                contentReady = true;
            }
        }
        clock.set(THURSDAY);
    }

    UUID user(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO auth.users (id, email) VALUES (?, ?)", id, "onb2-" + id + "@example.test");
        jdbc.update("UPDATE users SET role = ?, status = 'active' WHERE user_id = ?", role, id);
        return id;
    }

    static MockHttpServletRequestBuilder as(UUID user, MockHttpServletRequestBuilder r) {
        return r.with(jwt().jwt(j -> j.subject(user.toString())));
    }

    JsonNode getJson(UUID user, String url) throws Exception {
        return JSON.readTree(mvc.perform(as(user, get(url))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    JsonNode submit(UUID user, String occupation, int minutes, String level) throws Exception {
        String body = """
                {"occupation":"%s","learningGoals":["travel"],"interests":["food"],"dailyGoalMinutes":%d,
                 "selfAssessedLevel":"%s"}
                """.formatted(occupation, minutes, level);
        return JSON.readTree(mvc.perform(as(user, post("/v1/onboarding/survey"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    @DisplayName("TC-ONB-01 learner mới: khảo sát 5 câu, tối đa 3 mục tiêu, 5/10/20/30 phút; chưa có trình độ")
    void newLearnerGetsTheFiveQuestionSurveyFirst() throws Exception {
        UUID learner = user("learner");

        JsonNode survey = getJson(learner, "/v1/onboarding/survey");

        assertThat(survey.get("questions").findValuesAsText("field")).containsExactly("occupation", "learning_goals",
                "interests", "daily_goal_minutes", "self_assessed_level");
        assertThat(survey.at("/questions/1/maxChoices").asInt()).isEqualTo(3);
        assertThat(survey.at("/questions/3/options").findValuesAsText("key")).containsExactly("5", "10", "20", "30");
        JsonNode me = getJson(learner, "/v1/me");
        assertThat(me.get("onboardingStatus").asText()).isEqualTo("surveyPending");
        assertThat(me.path("cefrLevel").asText("")).isIn("", "null");

        mvc.perform(as(learner, post("/v1/onboarding/survey")).contentType(MediaType.APPLICATION_JSON).content("""
                {"occupation":"working","learningGoals":["travel","work","school","certificate"],"interests":[],
                 "dailyGoalMinutes":10,"selfAssessedLevel":"A1"}
                """)).andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("TC-ONB-02 trả lời ứng với A1: không thi xếp lớp, Roadmap mở ở A1")
    void a1AnswersSkipPlacementAndOpenTheRoadmapAtA1() throws Exception {
        UUID learner = user("learner");

        JsonNode result = submit(learner, "university", 10, "A1");

        assertThat(result.get("orientedLevel").asText()).isEqualTo("A1");
        assertThat(result.get("nextStep").asText()).isEqualTo("done");
        assertThat(getJson(learner, "/v1/me").get("cefrLevel").asText()).isEqualTo("A1");
        assertThat(getJson(learner, "/v1/roadmap").get("currentLevel").asText()).isEqualTo("A1");
        mvc.perform(as(learner, post("/v1/placement-test/start"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PLACEMENT_NOT_REQUIRED"));
    }

    @Test
    @DisplayName("TC-ONB-12 (API) đổi thời gian học 10 -> 20 phút: lưu lại và Daily kế tiếp theo cỡ mới")
    void editedStudyTimeChangesTheNextDailyChallengeSize() throws Exception {
        UUID learner = user("learner");
        submit(learner, "working", 10, "A1");
        assertThat(getJson(learner, "/v1/onboarding/survey").at("/answers/dailyGoalMinutes").asInt()).isEqualTo(10);
        assertThat(getJson(learner, "/v1/challenge/daily").get("totalCount").asInt()).isEqualTo(12);

        submit(learner, "working", 20, "A1");
        clock.advance(Duration.ofDays(1));

        assertThat(getJson(learner, "/v1/onboarding/survey").at("/answers/dailyGoalMinutes").asInt()).isEqualTo(20);
        assertThat(getJson(learner, "/v1/challenge/daily").get("totalCount").asInt()).isEqualTo(15);
    }

    @Test
    @DisplayName("TC-ONB-15 mỗi tổ hợp cho đúng một trình độ; Admin đổi B1 -> B2 có hiệu lực ngay")
    void everyCombinationMapsToOneLevelAndTheTableIsConfigurable() throws Exception {
        List<String> occupations = getJson(user("learner"), "/v1/onboarding/survey").at("/questions/0/options")
                .findValuesAsText("key");
        assertThat(occupations).hasSize(4);
        for (String occupation : occupations) {
            for (String level : LEVELS) {
                assertThat(submit(user("learner"), occupation, 10, level).get("orientedLevel").asText())
                        .as("%s + %s", occupation, level).isEqualTo(level);
            }
        }

        UUID admin = user("admin");
        List<RuleInput> original = mapping.view().rules().stream()
                .map(r -> new RuleInput(r.pattern(), r.cefrLevel())).toList();
        try {
            mvc.perform(as(admin, put("/v1/admin/survey-mapping")).contentType(MediaType.APPLICATION_JSON).content("""
                    {"rules":[{"pattern":{"self_assessed_level":"C2"},"cefrLevel":"C2"},
                              {"pattern":{"self_assessed_level":"C1"},"cefrLevel":"C1"},
                              {"pattern":{"self_assessed_level":"B2"},"cefrLevel":"B2"},
                              {"pattern":{"self_assessed_level":"B1"},"cefrLevel":"B2"},
                              {"pattern":{"self_assessed_level":"A2"},"cefrLevel":"A2"},
                              {"pattern":{},"cefrLevel":"A1"}]}
                    """)).andExpect(status().isOk());

            assertThat(submit(user("learner"), "university", 10, "B1").get("orientedLevel").asText()).isEqualTo("B2");
        } finally {
            mapping.replace(admin, original);
        }
    }
}
