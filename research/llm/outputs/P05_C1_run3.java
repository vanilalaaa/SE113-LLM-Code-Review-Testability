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
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * UC-23: Grades submissions using deterministic rules + one LLM call (with 1 retry on transient failure),
 * filters generated content (BR-15), calculates scores and star bands, and queues worthy vocabulary
 * into the SRS review queue (BR-9, BR-30).
 * Never logs raw submission text.
 */
@Service
public class WritingGradingService implements GradeWritingUseCase {

    static final String TEMPLATE = "writing_grading";
    static final String TIMEOUT_SETTING = "ai.grading_timeout_ms";
    static final String MAX_ATTEMPTS_SETTING = "writing.grading_max_attempts";
    static final String RETRY_DELAY_SETTING = "writing.grading_retry_delay_minutes";
    static final String REPETITION_SETTING = "writing.repetition_min_count";
    static final String VOCAB_MAX_SETTING = "writing.vocab_suggestions_max";
    static final String STAR_BANDS_SETTING = "star.writing_bands";

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final Logger log = LoggerFactory.getLogger(WritingGradingService.class);

    private final WritingSubmissionPort submissions;
    private final WritingPromptPort prompts;
    private final LlmPort llm;
    private final ContentFilterPort contentFilter;
    private final GetCurrentUserUseCase users;
    private final VocabularyCatalogUseCase vocabulary;
    private final ReviewQueueUseCase reviewQueue;
    private final SettingsPort settings;
    private final ClockPort clock;
    private final IdGeneratorPort ids;
    private final WritingGradedEventPort gradedEvents;

    public WritingGradingService(
            WritingSubmissionPort submissions,
            WritingPromptPort prompts,
            LlmPort llm,
            ContentFilterPort contentFilter,
            GetCurrentUserUseCase users,
            VocabularyCatalogUseCase vocabulary,
            ReviewQueueUseCase reviewQueue,
            SettingsPort settings,
            ClockPort clock,
            IdGeneratorPort ids,
            WritingGradedEventPort gradedEvents
    ) {
        this.submissions = submissions;
        this.prompts = prompts;
        this.llm = llm;
        this.contentFilter = contentFilter;
        this.users = users;
        this.vocabulary = vocabulary;
        this.reviewQueue = reviewQueue;
        this.settings = settings;
        this.clock = clock;
        this.ids = ids;
        this.gradedEvents = gradedEvents;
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
        Instant lockUntil = now.plus(timeout.multipliedBy(2)).plusSeconds(60);

        Claimed claimed = submissions.claim(submissionId, now, lockUntil).orElse(null);
        if (claimed == null) {
            return;
        }

        UserAccount learner = users.currentUser(claimed.userId());
        String text = claimed.text();
        List<Sentence> sentences = TextAnalysis.splitSentences(text);
        List<RepeatedWord> repeated = TextAnalysis.repeatedContentWords(text, settings.requiredInt(REPETITION_SETTING));

        LlmResult<GradingResponse> result;
        try {
            Map<String, String> vars = buildPromptVariables(claimed, learner, sentences, repeated);
            result = callWithOneRetry(vars, timeout);
        } catch (AiCallException e) {
            handleFailure(claimed, e);
            return;
        } catch (RuntimeException e) {
            log.error("Writing grading unhandled error: submission={}, type={}", claimed.submissionId(), e.getClass().getSimpleName(), e);
            handleFailure(claimed, new AiCallException(AiCallException.Kind.UPSTREAM_ERROR, "grading error", e));
            return;
        }

        saveResult(claimed, learner, sentences, repeated, result);
    }

    private LlmResult<GradingResponse> callWithOneRetry(Map<String, String> vars, Duration timeout) {
        try {
            return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
        } catch (AiCallException first) {
            if (first.kind() == AiCallException.Kind.SAFETY_BLOCKED) {
                throw first;
            }
            log.warn("Initial AI grading call failed ({}), retrying once...", first.kind());
            return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
        }
    }

    private void handleFailure(Claimed claimed, AiCallException e) {
        int maxAttempts = settings.requiredInt(MAX_ATTEMPTS_SETTING);
        boolean isPermanentFailure = e.kind() == AiCallException.Kind.SAFETY_BLOCKED || claimed.attempts() >= maxAttempts;

        if (isPermanentFailure) {
            submissions.markFailed(claimed.submissionId());
            log.warn("Writing grading failed permanently: submission={}, attempt={}, kind={}",
                    claimed.submissionId(), claimed.attempts(), e.kind());
        } else {
            Instant nextRetry = clock.now().plus(Duration.ofMinutes(settings.requiredInt(RETRY_DELAY_SETTING)));
            submissions.markRetryQueued(claimed.submissionId(), nextRetry);
            log.info("Writing grading queued for retry: submission={}, attempt={}, kind={}",
                    claimed.submissionId(), claimed.attempts(), e.kind());
        }
    }

    private Map<String, String> buildPromptVariables(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated
    ) {
        BankPrompt prompt = claimed.promptQuestionId() == null
                ? null
                : prompts.activePrompt(claimed.promptQuestionId()).orElse(null);

        WordLimits limits = resolveWordLimits(prompt);

        Map<String, String> vars = new HashMap<>();
        vars.put("level", learner.cefrLevel() == null ? "unknown (assume A2)" : learner.cefrLevel());
        vars.put("prompt_text", claimed.promptText() == null ? "(free writing, no prompt)" : claimed.promptText());
        vars.put("scoring_note", prompt == null || prompt.rubricHint() == null ? "(none)" : prompt.rubricHint());
        vars.put("min_words", String.valueOf(limits.min()));
        vars.put("max_words", String.valueOf(limits.max()));
        vars.put("word_count", String.valueOf(claimed.wordCount()));
        vars.put("numbered_sentences", sentences.stream()
                .map(s -> "[" + s.index() + "] " + s.text())
                .collect(Collectors.joining("\n")));
        vars.put("repeated_words", repeated.isEmpty() ? "(none)" : repeated.stream()
                .map(r -> r.word() + " (" + r.count() + "x)")
                .collect(Collectors.joining(", ")));
        return vars;
    }

    private WordLimits resolveWordLimits(BankPrompt prompt) {
        int min = WritingSubmissionService.MIN_WORDS;
        int max = WritingSubmissionService.MAX_WORDS;
        if (prompt != null) {
            if (prompt.minWords() != null) {
                min = Math.max(min, prompt.minWords());
            }
            if (prompt.maxWords() != null) {
                max = Math.min(max, prompt.maxWords());
            }
        }
        return new WordLimits(min, max);
    }

    private void saveResult(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated,
            LlmResult<GradingResponse> result
    ) {
        GradingResponse response = result.value();

        List<IssueRecord> issues = filterAndLocateIssues(claimed.text(), sentences, response.issues());
        List<String> cleanRewrites = response.rewrites().stream()
                .filter(r -> r != null && !r.isBlank() && isClean(r))
                .toList();
        boolean commentClean = isClean(response.comment());

        CriterionScores criteria = new CriterionScores(
                response.criteria().taskAchievement(),
                response.criteria().coherence(),
                response.criteria().vocabulary(),
                response.criteria().grammar()
        );

        int score = criteria.total();
        int stars = calculateStars(score);
        List<SuggestionToSave> suggestions = selectWords(claimed.userId(), learner, repeated, response);

        Map<String, Object> aiFeedback = buildAiFeedback(response.comment(), commentClean, cleanRewrites);
        Instant gradedAt = clock.now();

        GradedSubmission submissionToSave = new GradedSubmission(
                claimed.submissionId(), score, criteria, stars, aiFeedback,
                result.templateVersion(), result.model(), gradedAt, issues, suggestions
        );

        if (!submissions.saveGraded(submissionToSave)) {
            return;
        }

        gradedEvents.writingGraded(new WritingGraded(claimed.submissionId(), claimed.userId(), stars, gradedAt));
        log.info("Writing graded successfully: submission={}, score={}, stars={}, issues={}, words={}, template v{}, model={}",
                claimed.submissionId(), score, stars, issues.size(), suggestions.size(), result.templateVersion(), result.model());
    }

    private List<IssueRecord> filterAndLocateIssues(String text, List<Sentence> sentences, List<GradingResponse.Issue> rawIssues) {
        List<AiIssue> aiIssues = rawIssues.stream()
                .map(i -> new AiIssue(i.sentenceIndex(), i.original(), i.suggestion(), i.category(), i.severity(), i.explanationVi()))
                .toList();

        return WritingGrading.locate(text, sentences, aiIssues).stream()
                .filter(i -> isClean(i.suggestion()) && isClean(i.explanationVi()))
                .map(i -> new IssueRecord(ids.newId(), i))
                .toList();
    }

    private int calculateStars(int score) {
        List<StarBand> bands = Arrays.stream(settings.requiredJson(STAR_BANDS_SETTING, BandSetting[].class))
                .map(b -> new StarBand(b.minScore(), b.stars()))
                .toList();
        return WritingGrading.stars(score, bands);
    }

    private Map<String, Object> buildAiFeedback(String comment, boolean commentClean, List<String> rewrites) {
        Map<String, Object> feedback = new LinkedHashMap<>();
        feedback.put("comment", commentClean ? comment : null);
        feedback.put("rewrites", rewrites);
        if (!commentClean) {
            feedback.put("comment_filtered", true);
        }
        return feedback;
    }

    private List<SuggestionToSave> selectWords(
            UUID userId,
            UserAccount learner,
            List<RepeatedWord> repeated,
            GradingResponse response
    ) {
        List<String> words = response.vocabCandidates().stream()
                .map(GradingResponse.VocabCandidate::word)
                .filter(w -> w != null && !w.isBlank())
                .toList();

        Map<String, CatalogueWord> catalogue = new HashMap<>();
        vocabulary.findCurated(words).forEach((word, entry) ->
                catalogue.put(word, new CatalogueWord(entry.vocabId(), CefrLevel.parse(entry.cefrLevel()))));

        Set<String> inPool = reviewQueue.wordsInReviewPool(userId, words);
        Set<String> repeatedWords = repeated.stream().map(RepeatedWord::word).collect(Collectors.toSet());

        List<WorthLearningWords.Candidate> candidates = response.vocabCandidates().stream()
                .filter(c -> isClean(c.meaningVi()))
                .map(c -> new WorthLearningWords.Candidate(c.learnerForm(), c.word(), c.reason(), c.meaningVi(), c.cefrLevel()))
                .toList();

        WorthLearningWords.Context context = new WorthLearningWords.Context(
                CefrLevel.parse(learner.cefrLevel()),
                repeatedWords,
                catalogue,
                inPool,
                settings.requiredInt(VOCAB_MAX_SETTING)
        );

        List<WorthLearningWords.Selected> selected = WorthLearningWords.select(candidates, context);
        LocalDate today = LocalDate.ofInstant(clock.now(), zoneOf(learner));

        return selected.stream()
                .map(word -> word.catalogueWord()
                        .map(catWord -> {
                            UUID cardId = reviewQueue.pushForReviewToday(userId, catWord.vocabId(), today);
                            return new SuggestionToSave(ids.newId(), userId, word, "auto_added", catWord.vocabId(), cardId);
                        })
                        .orElseGet(() -> new SuggestionToSave(ids.newId(), userId, word, "suggested", null, null)))
                .toList();
    }

    private boolean isClean(String text) {
        return text == null || text.isBlank() || contentFilter.check(text).allowed();
    }

    private static ZoneId zoneOf(UserAccount learner) {
        if (learner == null || learner.timezone() == null || learner.timezone().isBlank()) {
            return DEFAULT_ZONE;
        }
        try {
            return ZoneId.of(learner.timezone());
        } catch (DateTimeException e) {
            log.warn("Invalid timezone '{}' for user {}; falling back to {}", learner.timezone(), learner.userId(), DEFAULT_ZONE);
            return DEFAULT_ZONE;
        }
    }

    private record WordLimits(int min, int max) {}

    record BandSetting(@JsonProperty("min_score") int minScore, int stars) {}
}