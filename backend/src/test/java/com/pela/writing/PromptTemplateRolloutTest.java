package com.pela.writing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pela.identity.application.port.in.GetCurrentUserUseCase;
import com.pela.identity.domain.UserAccount;
import com.pela.notification.application.port.in.NotifyUseCase;
import com.pela.platform.adapter.out.gemini.GeminiLlmAdapter;
import com.pela.platform.adapter.out.persistence.JdbcPromptTemplateAdapter;
import com.pela.roadmap.application.port.in.VocabularyCatalogUseCase;
import com.pela.shared.application.port.out.ContentFilterPort.ContentCheck;
import com.pela.shared.application.port.out.PromptTemplatePort.PromptTemplate;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.application.usecase.AiRetry;
import com.pela.srs.application.port.in.PromoteMisusedWordsUseCase;
import com.pela.srs.application.port.in.ReviewQueueUseCase;
import com.pela.support.MutableClock;
import com.pela.writing.application.port.out.WritingGradedEventPort;
import com.pela.writing.application.port.out.WritingPromptPort;
import com.pela.writing.application.port.out.WritingSubmissionPort;
import com.pela.writing.application.port.out.WritingSubmissionPort.Claimed;
import com.pela.writing.application.port.out.WritingSubmissionPort.GradedSubmission;
import com.pela.writing.application.usecase.WritingGradingService;
import jakarta.validation.Validation;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * Lab 1 TC-AI-08 (MNT-4): chấm bài qua đúng chuỗi thật WritingGradingService -> GeminiLlmAdapter ->
 * JdbcPromptTemplateAdapter; chỉ bảng prompt_template, máy chủ Gemini và nơi lưu bài là giả. Đồng hồ tự tua.
 */
class PromptTemplateRolloutTest {

    private static final UUID USER = UUID.randomUUID();
    private static final String GRADING = "{\"criteria\":{\"task_achievement\":20,\"coherence\":18,\"vocabulary\":15,"
            + "\"grammar\":22},\"issues\":[],\"rewrites\":[],\"vocab_candidates\":[],\"comment\":\"Tốt.\"}";
    private static final Map<String, String> SETTINGS = Map.of(
            "ai.model.text", "\"gemini-3.8-flash\"",
            "ai.safety.block_threshold", "\"BLOCK_LOW_AND_ABOVE\"",
            "ai.grading_timeout_ms", "20000",
            "writing.grading_max_attempts", "3",
            "writing.grading_retry_delay_minutes", "5",
            "writing.repetition_min_count", "3",
            "writing.vocab_suggestions_max", "3",
            "star.writing_bands", "[{\"min_score\":60,\"stars\":3}]",
            "ai.rate_limit.max_retry_after_ms", "30000",
            "ai.quota_reset_timezone", "\"America/Los_Angeles\"");

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-26T03:00:00Z"));
    private final AtomicInteger activeVersion = new AtomicInteger(2);
    private final List<GradedSubmission> saved = new ArrayList<>();
    private final RestClient.Builder http = RestClient.builder().baseUrl("https://gemini.test/v1beta");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(http).build();
    private final WritingGradingService service = service();

    @Test
    @DisplayName("TC-AI-08 T+4:59 còn dùng và lưu version 2; T+5:00 dùng và lưu version 3")
    void newTemplateVersionIsUsedAfterTheFiveMinuteCache() {
        expectPromptOfVersion(2);
        expectPromptOfVersion(2);
        expectPromptOfVersion(3);

        service.gradeOne(UUID.randomUUID());
        activeVersion.set(3);
        clock.advance(Duration.ofMinutes(4).plusSeconds(59));
        service.gradeOne(UUID.randomUUID());
        clock.advance(Duration.ofSeconds(1));
        service.gradeOne(UUID.randomUUID());

        server.verify();
        assertThat(saved).extracting(GradedSubmission::promptVersion).containsExactly(2, 2, 3);
    }

    private void expectPromptOfVersion(int version) {
        server.expect(requestTo("https://gemini.test/v1beta/models/gemini-3.8-flash:generateContent"))
                .andExpect(content().string(Matchers.containsString("grading template v" + version)))
                .andRespond(withSuccess("{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":"
                        + new ObjectMapper().valueToTree(GRADING) + "}]},\"finishReason\":\"STOP\"}]}",
                        MediaType.APPLICATION_JSON));
    }

    @SuppressWarnings("unchecked")
    private WritingGradingService service() {
        SettingsPort settings = key -> Optional.ofNullable(SETTINGS.get(key));
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(RowMapper.class), eq("writing_grading"))).thenAnswer(call -> List.of(
                new PromptTemplate("writing_grading", activeVersion.get(), "grading template v" + activeVersion.get(),
                        "Grade this essay", "{\"type\":\"object\"}", 0.2)));
        var llm = new GeminiLlmAdapter(http.build(), new JdbcPromptTemplateAdapter(jdbc, clock), settings,
                Validation.buildDefaultValidatorFactory().getValidator(), new ObjectMapper());

        WritingSubmissionPort submissions = mock(WritingSubmissionPort.class);
        when(submissions.claim(any(), any(), any())).thenAnswer(call -> Optional.of(
                new Claimed(call.getArgument(0), USER, "I go to school every day.", null, null, 6, 1)));
        when(submissions.saveGraded(any())).thenAnswer(call -> saved.add(call.getArgument(0)));
        UserAccount learner = mock(UserAccount.class);
        when(learner.cefrLevel()).thenReturn("B1");
        when(learner.timezone()).thenReturn("Asia/Ho_Chi_Minh");
        GetCurrentUserUseCase users = mock(GetCurrentUserUseCase.class);
        when(users.currentUser(USER)).thenReturn(learner);
        VocabularyCatalogUseCase vocabulary = mock(VocabularyCatalogUseCase.class);
        when(vocabulary.findCurated(any())).thenReturn(Map.of());
        ReviewQueueUseCase reviewQueue = mock(ReviewQueueUseCase.class);
        when(reviewQueue.wordsInReviewPool(eq(USER), any())).thenReturn(Set.of());
        return new WritingGradingService(submissions, mock(WritingPromptPort.class), llm,
                text -> new ContentCheck(true, List.of()), users, vocabulary, reviewQueue,
                mock(PromoteMisusedWordsUseCase.class), settings, clock, UUID::randomUUID,
                mock(WritingGradedEventPort.class), mock(NotifyUseCase.class),
                new AiRetry(settings, d -> { }, clock, () -> 0.0));
    }
}
