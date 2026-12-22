package com.pela.writing.application.usecase;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.pela.identity.application.port.in.GetCurrentUserUseCase;
import com.pela.identity.domain.UserAccount;
import com.pela.roadmap.application.port.in.VocabularyCatalogUseCase;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.ClockPort;
import com.pela.shared.application.port.out.ContentFilterPort;
import com.pela.shared.application.port.out.IdGeneratorPort;
import com.pela.shared.application.port.out.LlmPort;
import com.pela.shared.application.port.out.LlmPort.LlmResult;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.srs.application.port.in.ReviewQueueUseCase;
import com.pela.writing.application.port.in.GradeWritingUseCase;
import com.pela.writing.application.port.out.WritingGradedEventPort;
import com.pela.writing.application.port.out.WritingGradedEventPort.WritingGraded;
import com.pela.writing.application.port.out.WritingPromptPort;
import com.pela.writing.application.port.out.WritingPromptPort.BankPrompt;
import com.pela.writing.application.port.out.WritingSubmissionPort;
import com.pela.writing.application.port.out.WritingSubmissionPort.Claimed;
import com.pela.writing.application.port.out.WritingSubmissionPort.GradedSubmission;
import com.pela.writing.application.port.out.WritingSubmissionPort.IssueRecord;
import com.pela.writing.application.port.out.WritingSubmissionPort.SuggestionToSave;
import com.pela.writing.domain.CefrLevel;
import com.pela.writing.domain.TextAnalysis;
import com.pela.writing.domain.TextAnalysis.RepeatedWord;
import com.pela.writing.domain.TextAnalysis.Sentence;
import com.pela.writing.domain.WorthLearningWords;
import com.pela.writing.domain.WorthLearningWords.CatalogueWord;
import com.pela.writing.domain.WritingGrading;
import com.pela.writing.domain.WritingGrading.AiIssue;
import com.pela.writing.domain.WritingGrading.CriterionScores;
import com.pela.writing.domain.WritingGrading.LocatedIssue;
import com.pela.writing.domain.WritingGrading.StarBand;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * UC-23: Grades essay submissions using rule-based analysis and an LLM call (with 1 retry on error).
 * Verifies and filters results, records scores/stars, and pushes curated vocabulary to SRS (BR-9).
 * Two consecutive failures -> retry_queued; attempts exhausted -> failed. Never logs essay contents.
 */
@Service
public class GradeWritingService implements GradeWritingUseCase {

    private static final Logger log = LoggerFactory.getLogger(GradeWritingService.class);

    private static final String TEMPLATE = "writing_grading";
    private static final String TIMEOUT_SETTING = "ai.grading_timeout_ms";
    private static final String MAX_ATTEMPTS_SETTING = "writing.grading_max_attempts";
    private static final String RETRY_DELAY_SETTING = "writing.grading_retry_delay_minutes";
    private static final String REPETITION_SETTING = "writing.repetition_min_count";
    private static final String VOCAB_MAX_SETTING = "writing.vocab_suggestions_max";
    private static final String STAR_BANDS_SETTING = "star.writing_bands";

    private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int DEFAULT_MIN_WORDS = 50;
    private static final int DEFAULT_MAX_WORDS = 500;

    private final WritingSubmissionPort submissions;
    private final WritingPromptPort prompts;
    private final LlmPort llm;
    private final ContentFilterPort contentFilter;
    private final GetCurrentUserUseCase users;
    private final VocabularyCatalogUseCase vocabulary;
    private final ReviewQueueUseCase reviewQueue;
    private final WritingGradedEventPort gradedEvents;
    private final SettingsPort settings;
    private final ClockPort clock;
    private final IdGeneratorPort ids;

    public GradeWritingService(
            WritingSubmissionPort submissions,
            WritingPromptPort prompts,
            LlmPort llm,
            ContentFilterPort contentFilter,
            GetCurrentUserUseCase users,
            VocabularyCatalogUseCase vocabulary,
            ReviewQueueUseCase reviewQueue,
            WritingGradedEventPort gradedEvents,
            SettingsPort settings,
            ClockPort clock,
            IdGeneratorPort ids) {
        this.submissions = submissions;
        this.prompts = prompts;
        this.llm = llm;
        this.contentFilter = contentFilter;
        this.users = users;
        this.vocabulary = vocabulary;
        this.reviewQueue = reviewQueue;
        this.gradedEvents = gradedEvents;
        this.settings = settings;
        this.clock = clock;
        this.ids = ids;
    }

    @Override
    public int gradeDue(int batchSize) {
        List<UUID> due = submissions.dueForGrading(clock.now(), batchSize);
        due.forEach(this::gradeOne);
        return due.size();
    }

    @Override
    public void gradeOne(UUID submissionId) {
        Duration timeout = Duration.ofMillis(settings.requiredInt(TIMEOUT_SETTING));
        Instant now = clock.now();

        // Lock submission long enough for 2 AI attempts + 60s buffer
        Instant lockUntil = now.plus(timeout.multipliedBy(2)).plusSeconds(60);
        Optional<Claimed> claimedOpt = submissions.claim(submissionId, now, lockUntil);

        if (claimedOpt.isEmpty()) {
            return;
        }

        Claimed claimed = claimedOpt.get();
        UserAccount learner = users.currentUser(claimed.userId());
        String text = claimed.text();

        List<Sentence> sentences = TextAnalysis.splitSentences(text);
        List<RepeatedWord> repeated = TextAnalysis.repeatedContentWords(
                text, settings.requiredInt(REPETITION_SETTING)
        );

        LlmResult<GradingResponse> result;
        try {
            Map<String, String> vars = buildPromptVariables(claimed, learner, sentences, repeated);
            result = callWithOneRetry(vars, timeout);
        } catch (AiCallException e) {
            handleFailure(claimed, e);
            return;
        } catch (RuntimeException e) {
            log.error("Writing grading unhandled error: submissionId={}, errorType={}", 
                    claimed.submissionId(), e.getClass().getSimpleName(), e);
            handleFailure(claimed, new AiCallException(AiCallException.Kind.UPSTREAM_ERROR, "Grading execution error", e));
            return;
        }

        saveResult(claimed, learner, sentences, repeated, result);
    }

    private LlmResult<GradingResponse> callWithOneRetry(Map<String, String> vars, Duration timeout) {
        try {
            return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
        } catch (AiCallException firstException) {
            if (firstException.kind() == AiCallException.Kind.SAFETY_BLOCKED) {
                throw firstException;
            }
            log.warn("First LLM grading attempt failed ({}), retrying once...", firstException.getMessage());
            return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
        }
    }

    private void handleFailure(Claimed claimed, AiCallException e) {
        int maxAttempts = settings.requiredInt(MAX_ATTEMPTS_SETTING);
        if (e.kind() == AiCallException.Kind.SAFETY_BLOCKED || claimed.attempts() >= maxAttempts) {
            submissions.markFailed(claimed.submissionId());
            log.warn("Writing grading marked as failed: submissionId={}, attempt={}, kind={}",
                    claimed.submissionId(), claimed.attempts(), e.kind());
        } else {
            Instant nextRetryTime = clock.now().plus(Duration.ofMinutes(settings.requiredInt(RETRY_DELAY_SETTING)));
            submissions.markRetryQueued(claimed.submissionId(), nextRetryTime);
            log.info("Writing grading queued for retry: submissionId={}, attempt={}, kind={}, nextRetry={}",
                    claimed.submissionId(), claimed.attempts(), e.kind(), nextRetryTime);
        }
    }

    private Map<String, String> buildPromptVariables(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated) {

        BankPrompt prompt = claimed.promptQuestionId() != null
                ? prompts.activePrompt(claimed.promptQuestionId()).orElse(null)
                : null;

        int minWords = resolveMinWords(prompt);
        int maxWords = resolveMaxWords(prompt);

        String numberedSentences = sentences.stream()
                .map(s -> "[" + s.index() + "] " + s.text())
                .collect(Collectors.joining("\n"));

        String repeatedWordsStr = repeated.isEmpty()
                ? "(none)"
                : repeated.stream()
                        .map(r -> r.word() + " (" + r.count() + "x)")
                        .collect(Collectors.joining(", "));

        Map<String, String> vars = new HashMap<>();
        vars.put("level", learner.cefrLevel() == null ? "unknown (assume A2)" : learner.cefrLevel());
        vars.put("prompt_text", claimed.promptText() == null ? "(free writing, no prompt)" : claimed.promptText());
        vars.put("scoring_note", (prompt == null || prompt.rubricHint() == null) ? "(none)" : prompt.rubricHint());
        vars.put("min_words", String.valueOf(minWords));
        vars.put("max_words", String.valueOf(maxWords));
        vars.put("word_count", String.valueOf(claimed.wordCount()));
        vars.put("numbered_sentences", numberedSentences);
        vars.put("repeated_words", repeatedWordsStr);

        return Collections.unmodifiableMap(vars);
    }

    private void saveResult(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated,
            LlmResult<GradingResponse> result) {

        GradingResponse response = result.value();
        String text = claimed.text();

        List<LocatedIssue> locatedIssues = WritingGrading.locate(
                text,
                sentences,
                response.issues().stream()
                        .map(i -> new AiIssue(i.sentenceIndex(), i.original(), i.suggestion(), i.category(), i.severity(), i.explanationVi()))
                        .toList()
        );

        List<IssueRecord> cleanIssues = locatedIssues.stream()
                .filter(i -> isClean(i.suggestion()) && isClean(i.explanationVi()))
                .map(i -> new IssueRecord(ids.newId(), i))
                .toList();

        List<String> cleanRewrites = response.rewrites().stream()
                .filter(r -> r != null && !r.isBlank() && isClean(r))
                .toList();

        boolean isCommentClean = isClean(response.comment());

        CriterionScores criteria = new CriterionScores(
                response.criteria().taskAchievement(),
                response.criteria().coherence(),
                response.criteria().vocabulary(),
                response.criteria().grammar()
        );

        int score = criteria.total();
        int stars = calculateStars(score);

        List<SuggestionToSave> suggestions = selectWords(claimed.userId(), learner, repeated, response);

        Map<String, Object> aiFeedback = new LinkedHashMap<>();
        aiFeedback.put("comment", isCommentClean ? response.comment() : null);
        aiFeedback.put("rewrites", cleanRewrites);
        if (!isCommentClean) {
            aiFeedback.put("comment_filtered", true);
        }

        Instant gradedAt = clock.now();
        GradedSubmission submission = new GradedSubmission(
                claimed.submissionId(),
                score,
                criteria,
                stars,
                aiFeedback,
                result.templateVersion(),
                result.model(),
                gradedAt,
                cleanIssues,
                suggestions
        );

        if (!submissions.saveGraded(submission)) {
            log.warn("Failed to save graded submission: submissionId={}", claimed.submissionId());
            return;
        }

        gradedEvents.writingGraded(new WritingGraded(claimed.submissionId(), claimed.userId(), stars, gradedAt));
        log.info("Writing graded successfully: submissionId={}, score={}, stars={}", claimed.submissionId(), score, stars);
    }

    private int calculateStars(int score) {
        BandSetting[] bands = settings.requiredJson(STAR_BANDS_SETTING, BandSetting[].class);
        List<StarBand> starBands = Arrays.stream(bands)
                .map(b -> new StarBand(b.minScore(), b.stars()))
                .toList();
        return WritingGrading.stars(score, starBands);
    }

    private List<SuggestionToSave> selectWords(
            UUID userId,
            UserAccount learner,
            List<RepeatedWord> repeated,
            GradingResponse response) {

        List<String> words = response.vocabCandidates().stream()
                .map(GradingResponse.VocabCandidate::word)
                .filter(w -> w != null && !w.isBlank())
                .toList();

        Map<String, CatalogueWord> catalogue = new HashMap<>();
        vocabulary.findCurated(words).forEach((word, entry) ->
                catalogue.put(word, new CatalogueWord(entry.vocabId(), CefrLevel.parse(entry.cefrLevel()))));

        Set<String> inPool = reviewQueue.wordsInReviewPool(userId, words);
        Set<String> repeatedWords = repeated.stream()
                .map(RepeatedWord::word)
                .collect(Collectors.toSet());

        List<WorthLearningWords.Selected> selected = WorthLearningWords.select(
                response.vocabCandidates().stream()
                        .filter(c -> isClean(c.meaningVi()))
                        .map(c -> new WorthLearningWords.Candidate(c.learnerForm(), c.word(), c.reason(), c.meaningVi(), c.cefrLevel()))
                        .toList(),
                new WorthLearningWords.Context(
                        CefrLevel.parse(learner.cefrLevel()),
                        repeatedWords,
                        catalogue,
                        inPool,
                        settings.requiredInt(VOCAB_MAX_SETTING)
                )
        );

        LocalDate today = LocalDate.ofInstant(clock.now(), resolveZoneId(learner));
        List<SuggestionToSave> suggestions = new ArrayList<>();

        for (WorthLearningWords.Selected word : selected) {
            if (word.catalogueWord().isPresent()) {
                UUID vocabId = word.catalogueWord().get().vocabId();
                UUID cardId = pushToReviewQueue(userId, vocabId, today);
                suggestions.add(new SuggestionToSave(ids.newId(), userId, word, "auto_added", vocabId, cardId));
            } else {
                suggestions.add(new SuggestionToSave(ids.newId(), userId, word, "suggested", null, null));
            }
        }
        return suggestions;
    }

    private UUID pushToReviewQueue(UUID userId, UUID vocabId, LocalDate today) {
        try {
            return reviewQueue.pushForReviewToday(userId, vocabId, today);
        } catch (Exception e) {
            log.warn("Failed to push vocab to review queue: userId={}, vocabId={}", userId, vocabId, e);
            return null;
        }
    }

    private boolean isClean(String text) {
        return text == null || text.isBlank() || contentFilter.check(text).allowed();
    }

    private static ZoneId resolveZoneId(UserAccount learner) {
        if (learner == null || learner.timezone() == null || learner.timezone().isBlank()) {
            return DEFAULT_ZONE_ID;
        }
        try {
            return ZoneId.of(learner.timezone());
        } catch (DateTimeException e) {
            log.warn("Invalid timezone '{}' for learner {}, falling back to default.", learner.timezone(), learner.id());
            return DEFAULT_ZONE_ID;
        }
    }

    private static int resolveMinWords(BankPrompt prompt) {
        return (prompt != null && prompt.minWords() != null)
                ? Math.max(DEFAULT_MIN_WORDS, prompt.minWords())
                : DEFAULT_MIN_WORDS;
    }

    private static int resolveMaxWords(BankPrompt prompt) {
        return (prompt != null && prompt.maxWords() != null)
                ? Math.min(DEFAULT_MAX_WORDS, prompt.maxWords())
                : DEFAULT_MAX_WORDS;
    }

    // --- DTOs / Schemas ---

    public record BandSetting(@JsonProperty("min_score") int minScore, int stars) {}

    public record GradingResponse(
            CriterionScoreResponse criteria,
            List<AiIssueResponse> issues,
            List<String> rewrites,
            String comment,
            List<VocabCandidate> vocabCandidates
    ) {
        public record CriterionScoreResponse(int taskAchievement(), int coherence(), int vocabulary(), int grammar()) {}
        public record AiIssueResponse(int sentenceIndex, String original, String suggestion, String category, String severity, String explanationVi) {}
        public record VocabCandidate(String learnerForm, String word, String reason, String meaningVi, String cefrLevel) {}
    }
}