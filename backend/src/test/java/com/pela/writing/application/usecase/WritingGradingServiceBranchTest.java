package com.pela.writing.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pela.identity.application.port.in.GetCurrentUserUseCase;
import com.pela.identity.domain.UserAccount;
import com.pela.notification.application.port.in.NotifyUseCase;
import com.pela.roadmap.application.port.in.VocabularyCatalogUseCase;
import com.pela.shared.application.port.out.ContentFilterPort;
import com.pela.shared.application.port.out.ContentFilterPort.ContentCheck;
import com.pela.shared.application.port.out.LlmPort;
import com.pela.shared.application.port.out.LlmPort.LlmResult;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.application.usecase.AiRetry;
import com.pela.srs.application.port.in.PromoteMisusedWordsUseCase;
import com.pela.srs.application.port.in.ReviewQueueUseCase;
import com.pela.writing.application.port.out.WritingGradedEventPort;
import com.pela.writing.application.port.out.WritingPromptPort;
import com.pela.writing.application.port.out.WritingPromptPort.BankPrompt;
import com.pela.writing.application.port.out.WritingSubmissionPort;
import com.pela.writing.application.port.out.WritingSubmissionPort.Claimed;
import com.pela.writing.application.port.out.WritingSubmissionPort.GradedSubmission;
import com.pela.writing.application.usecase.GradingResponse.Criteria;
import com.pela.writing.application.usecase.GradingResponse.Issue;
import com.pela.writing.application.usecase.GradingResponse.VocabCandidate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * SE113 branch tests for WritingGradingService.gradeOne(): prompt/learner fallbacks in promptVariables,
 * BR-15 filtering, rewrite and comment cleaning, and the vocabulary word filter. Targets the branches the
 * existing WritingGradingServiceTest does not reach (JaCoCo report at commit f9ce0cf).
 */
class WritingGradingServiceBranchTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");
    private static final UUID SUBMISSION = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID QUESTION = UUID.randomUUID();
    private static final String TEXT = "I goes to school every day. My school is big. I like my school very much.";
    private static final Map<String, String> SETTINGS = Map.of(
            "ai.grading_timeout_ms", "8000",
            "writing.grading_max_attempts", "3",
            "writing.grading_retry_delay_minutes", "5",
            "writing.repetition_min_count", "3",
            "writing.vocab_suggestions_max", "3",
            "star.writing_bands",
            "[{\"min_score\":90,\"stars\":5},{\"min_score\":75,\"stars\":4},{\"min_score\":60,\"stars\":3},"
                    + "{\"min_score\":40,\"stars\":2},{\"min_score\":20,\"stars\":1}]");

    private final WritingSubmissionPort submissions = mock(WritingSubmissionPort.class);
    private final WritingPromptPort prompts = mock(WritingPromptPort.class);
    private final LlmPort llm = mock(LlmPort.class);
    private final GetCurrentUserUseCase users = mock(GetCurrentUserUseCase.class);
    private final VocabularyCatalogUseCase vocabulary = mock(VocabularyCatalogUseCase.class);
    private final ReviewQueueUseCase reviewQueue = mock(ReviewQueueUseCase.class);
    private final PromoteMisusedWordsUseCase promoteWords = mock(PromoteMisusedWordsUseCase.class);
    private final NotifyUseCase notifications = mock(NotifyUseCase.class);
    private final WritingGradedEventPort events = mock(WritingGradedEventPort.class);
    private final SettingsPort settings = key -> Optional.ofNullable(SETTINGS.get(key));
    /** Chặn mọi đoạn có chữ "badword". */
    private final ContentFilterPort filter = text -> text.contains("badword")
            ? new ContentCheck(false, List.of("badword")) : new ContentCheck(true, List.of());

    private WritingGradingService service;

    @BeforeEach
    void setUp() {
        service = new WritingGradingService(submissions, prompts, llm, filter, users, vocabulary, reviewQueue,
                promoteWords, settings, () -> NOW, UUID::randomUUID, events, notifications,
                new AiRetry(settings, d -> { }, () -> NOW, () -> 0.0));
        UserAccount learnerB1 = learner("B1");
        when(users.currentUser(USER)).thenReturn(learnerB1);
        when(vocabulary.findCurated(any())).thenReturn(Map.of());
        when(reviewQueue.wordsInReviewPool(eq(USER), any())).thenReturn(java.util.Set.of());
        when(submissions.saveGraded(any())).thenReturn(true);
    }

    private static UserAccount learner(String cefrLevel) {
        UserAccount learner = mock(UserAccount.class);
        when(learner.cefrLevel()).thenReturn(cefrLevel);
        when(learner.timezone()).thenReturn("Asia/Ho_Chi_Minh");
        return learner;
    }

    private void claimed(String text, String promptText, UUID questionId) {
        when(submissions.claim(eq(SUBMISSION), eq(NOW), any()))
                .thenReturn(Optional.of(new Claimed(SUBMISSION, USER, text, promptText, questionId,
                        text.split("\\s+").length, 1)));
    }

    private void llmReturns(GradingResponse response) {
        when(llm.generateJson(eq("writing_grading"), anyMap(), eq(GradingResponse.class), any(Duration.class)))
                .thenReturn(new LlmResult<>(response, 2, "gemini-3.8-flash"));
    }

    private static GradingResponse response(List<Issue> issues, List<String> rewrites, List<VocabCandidate> words,
            String comment) {
        return new GradingResponse(new Criteria(20, 18, 15, 22), issues, rewrites, words, comment);
    }

    private Map<String, String> sentVariables() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> captor = ArgumentCaptor.forClass(Map.class);
        verify(llm).generateJson(eq("writing_grading"), captor.capture(), eq(GradingResponse.class), any(Duration.class));
        return captor.getValue();
    }

    private GradedSubmission saved() {
        ArgumentCaptor<GradedSubmission> captor = ArgumentCaptor.forClass(GradedSubmission.class);
        verify(submissions).saveGraded(captor.capture());
        return captor.getValue();
    }

    @Test
    void freeWritingWithoutLearnerLevelUsesDefaultPromptVariables() {
        UserAccount learnerNoLevel = learner(null);
        when(users.currentUser(USER)).thenReturn(learnerNoLevel);
        claimed(TEXT, null, null);
        llmReturns(response(List.of(), List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        Map<String, String> vars = sentVariables();
        assertThat(vars)
                .containsEntry("level", "unknown (assume A2)")
                .containsEntry("prompt_text", "(free writing, no prompt)")
                .containsEntry("scoring_note", "(none)")
                .containsEntry("min_words", String.valueOf(WritingSubmissionService.MIN_WORDS))
                .containsEntry("max_words", String.valueOf(WritingSubmissionService.MAX_WORDS));
    }

    @Test
    void promptIdWithoutActivePromptFallsBackToDefaults() {
        claimed(TEXT, "Describe your weekend.", QUESTION);
        when(prompts.activePrompt(QUESTION)).thenReturn(Optional.empty());
        llmReturns(response(List.of(), List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        assertThat(sentVariables())
                .containsEntry("prompt_text", "Describe your weekend.")
                .containsEntry("scoring_note", "(none)")
                .containsEntry("min_words", String.valueOf(WritingSubmissionService.MIN_WORDS))
                .containsEntry("max_words", String.valueOf(WritingSubmissionService.MAX_WORDS));
    }

    @Test
    void promptWithoutWordBoundsOrRubricUsesDefaultRange() {
        claimed(TEXT, "Describe your weekend.", QUESTION);
        when(prompts.activePrompt(QUESTION))
                .thenReturn(Optional.of(new BankPrompt(QUESTION, "Describe your weekend.", null, null, null)));
        llmReturns(response(List.of(), List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        assertThat(sentVariables())
                .containsEntry("scoring_note", "(none)")
                .containsEntry("min_words", String.valueOf(WritingSubmissionService.MIN_WORDS))
                .containsEntry("max_words", String.valueOf(WritingSubmissionService.MAX_WORDS));
    }

    @Test
    void promptBoundsAreClampedToSystemLimits() {
        claimed(TEXT, "Describe your weekend.", QUESTION);
        when(prompts.activePrompt(QUESTION))
                .thenReturn(Optional.of(new BankPrompt(QUESTION, "Describe your weekend.", 5, 1000, "Focus on tense")));
        llmReturns(response(List.of(), List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        // min 5 is raised to the system minimum; max 1000 is capped at the system maximum
        assertThat(sentVariables())
                .containsEntry("scoring_note", "Focus on tense")
                .containsEntry("min_words", String.valueOf(WritingSubmissionService.MIN_WORDS))
                .containsEntry("max_words", String.valueOf(WritingSubmissionService.MAX_WORDS));
    }

    @Test
    void textWithoutRepeatedContentWordsShowsNone() {
        String text = "Cats sleep. Dogs run. Birds fly.";
        claimed(text, null, null);
        llmReturns(response(List.of(), List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        assertThat(sentVariables()).containsEntry("repeated_words", "(none)");
    }

    @Test
    void issuesWithUnsafeSuggestionOrExplanationAreDroppedAndCleanOnesKept() {
        claimed(TEXT, null, null);
        llmReturns(response(List.of(
                        new Issue(0, "goes", "badword", "grammar", "error", "giải thích"),
                        new Issue(2, "very much", "fix", "grammar", "error", "badword here"),
                        new Issue(0, "school", "fix", "grammar", "error", "giải thích")),
                List.of(), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        assertThat(saved().issues()).hasSize(1);
    }

    @Test
    void blankAndUnsafeRewritesAreDropped() {
        claimed(TEXT, null, null);
        llmReturns(response(List.of(), List.of("   ", "badword rewrite", "I go to school every day."), List.of(), "ok"));

        service.gradeOne(SUBMISSION);

        assertThat(saved().aiFeedback()).containsEntry("rewrites", List.of("I go to school every day."));
    }

    @Test
    void missingCommentIsStoredAsNullWithoutFilterFlag() {
        claimed(TEXT, null, null);
        llmReturns(response(List.of(), List.of(), List.of(), null));

        service.gradeOne(SUBMISSION);

        assertThat(saved().aiFeedback())
                .containsEntry("comment", null)
                .doesNotContainKey("comment_filtered");
    }

    @Test
    void blankCommentIsTreatedAsCleanAndKept() {
        claimed(TEXT, null, null);
        llmReturns(response(List.of(), List.of(), List.of(), "   "));

        service.gradeOne(SUBMISSION);

        assertThat(saved().aiFeedback())
                .containsEntry("comment", "   ")
                .doesNotContainKey("comment_filtered");
    }

    @Test
    void blankVocabularyWordsAreIgnoredWhenLookingUpCatalogue() {
        claimed(TEXT, null, null);
        llmReturns(response(List.of(), List.of(), List.of(
                        new VocabCandidate("nice", null, "reason", "đẹp", "A1"),
                        new VocabCandidate("  ", "   ", "reason", "tốt", "A1"),
                        new VocabCandidate("nice", "nice", "reason", "đẹp", "A1")),
                "ok"));

        service.gradeOne(SUBMISSION);

        verify(vocabulary).findCurated(List.of("nice"));
    }
}
