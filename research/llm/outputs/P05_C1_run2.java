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
import java.util.Collections;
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
 * UC-23: Graded via rules + single LLM call (1 retry on non-safety failures), output filtering,
 * score/stars persistence, and SRS integration (BR-9).
 * Two consecutive failures -> retry_queued; exhausted attempts -> failed. Never logs submission body.
 */
@Service
public class WritingGradingService implements GradeWritingUseCase {

    private static final Logger log = LoggerFactory.getLogger(WritingGradingService.class);

    static final String TEMPLATE = "writing_grading";
    static final String TIMEOUT_SETTING = "ai.grading_timeout_ms";
    static final String MAX_ATTEMPTS_SETTING = "writing.grading_max_attempts";
    static final String RETRY_DELAY_SETTING = "writing.grading_retry_delay_minutes";
    static final String REPETITION_SETTING = "writing.repetition_min_count";
    static final String VOCAB_MAX_SETTING = "writing.vocab_suggestions_max";
    static final String STAR_BANDS_SETTING = "star.writing_bands";

    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String STATUS_AUTO_ADDED = "auto_added";
    private static final String STATUS_SUGGESTED = "suggested";
    private static final String DEFAULT_CEFR_LEVEL = "unknown (assume A2)";
    private static final String NO_PROMPT_TEXT = "(free writing, no prompt)";
    private static final String NO_HINT = "(none)";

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

    public WritingGradingService(WritingSubmissionPort submissions,
                                 WritingPromptPort prompts,
                                 LlmPort llm,
                                 ContentFilterPort contentFilter,
                                 GetCurrentUserUseCase users,
                                 VocabularyCatalogUseCase vocabulary,
                                 ReviewQueueUseCase reviewQueue,
                                 SettingsPort settings,
                                 ClockPort clock,
                                 IdGeneratorPort ids,
                                 WritingGradedEventPort gradedEvents) {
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
        Instant leaseUntil = now.plus(timeout.multipliedBy(2)).plusSeconds(60);

        Claimed claimed = submissions.claim(submissionId, now, leaseUntil).orElse(null);
        if (claimed == null) {
            return;
        }

        UserAccount learner = users.currentUser(claimed.userId());
        String text = claimed.text();
        List<Sentence> sentences = TextAnalysis.splitSentences(text);
        List<RepeatedWord> repeated = TextAnalysis.repeatedContentWords(text, settings.requiredInt(REPETITION_SETTING));

        LlmResult<GradingResponse> result;
        try {
            Map<String, String> vars = promptVariables(claimed, learner, sentences, repeated);
            result = callWithOneRetry(vars, timeout);
        } catch (AiCallException e) {
            handleFailure(claimed, e);
            return;
        } catch (RuntimeException e) {
            log.error("Writing grading error: submission={}, error={}", claimed.submissionId(), e.getClass().getSimpleName(), e);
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
            log.warn("First LLM grading attempt failed ({}); retrying once", first.kind());
            return llm.generateJson(TEMPLATE, vars, GradingResponse.class, timeout);
        }
    }

    private void handleFailure(Claimed claimed, AiCallException e) {
        int maxAttempts = settings.requiredInt(MAX_ATTEMPTS_SETTING);
        if (e.kind() == AiCallException.Kind.SAFETY_BLOCKED || claimed.attempts() >= maxAttempts) {
            submissions.markFailed(claimed.submissionId());
            log.warn("Writing grading failed: submission={}, attempt={}, kind={}",
                    claimed.submissionId(), claimed.attempts(), e.kind());
        } else {
            Instant next = clock.now().plus(Duration.ofMinutes(settings.requiredInt(RETRY_DELAY_SETTING)));
            submissions.markRetryQueued(claimed.submissionId(), next);
            log.info("Writing grading queued for retry: submission={}, attempt={}, kind={}",
                    claimed.submissionId(), claimed.attempts(), e.kind());
        }
    }

    private Map<String, String> promptVariables(Claimed claimed,
                                                UserAccount learner,
                                                List<Sentence> sentences,
                                                List<RepeatedWord> repeated) {
        WritingPromptPort.BankPrompt prompt = claimed.promptQuestionId() == null ? null
                : prompts.activePrompt(claimed.promptQuestionId()).orElse(null);

        int min = prompt != null && prompt.minWords() != null
                ? Math.max(WritingSubmissionService.MIN_WORDS, prompt.minWords())
                : WritingSubmissionService.MIN_WORDS;
        int max = prompt != null && prompt.maxWords() != null
                ? Math.min(WritingSubmissionService.MAX_WORDS, prompt.maxWords())
                : WritingSubmissionService.MAX_WORDS;

        Map<String, String> vars = new HashMap<>();
        vars.put("level", learner.cefrLevel() == null ? DEFAULT_CEFR_LEVEL : learner.cefrLevel());
        vars.put("prompt_text", claimed.promptText() == null ? NO_PROMPT_TEXT : claimed.promptText());
        vars.put("scoring_note", prompt == null || prompt.rubricHint() == null ? NO_HINT : prompt.rubricHint());
        vars.put("min_words", String.valueOf(min));
        vars.put("max_words", String.valueOf(max));
        vars.put("word_count", String.valueOf(claimed.wordCount()));
        vars.put("numbered_sentences", sentences.stream()
                .map(s -> "[" + s.index() + "] " + s.text())
                .collect(Collectors.joining("\n")));
        vars.put("repeated_words", repeated.isEmpty() ? NO_HINT : repeated.stream()
                .map(r -> r.word() + " (" + r.count() + "x)")
                .collect(Collectors.joining(", ")));
        return vars;
    }

    private void saveResult(Claimed claimed,
                            UserAccount learner,
                            List<Sentence> sentences,
                            List<RepeatedWord> repeated,
                            LlmResult<GradingResponse> result) {
        GradingResponse response = result.value();
        List<IssueRecord> issues = buildIssues(claimed.text(), sentences, safeList(response.issues()));

        CriterionScores criteria = new CriterionScores(
                response.criteria().taskAchievement(),
                response.criteria().coherence(),
                response.criteria().vocabulary(),
                response.criteria().grammar()
        );
        int score = criteria.total();
        int stars = calculateStars(score);

        List<SuggestionToSave> suggestions = selectWords(claimed.userId(), learner, repeated, response);
        Map<String, Object> aiFeedback = buildAiFeedback(response);

        Instant gradedAt = clock.now();
        boolean saved = submissions.saveGraded(new GradedSubmission(
                claimed.submissionId(), score, criteria, stars, aiFeedback,
                result.templateVersion(), result.model(), gradedAt, issues, suggestions));
        if (!saved) {
            return;
        }

        gradedEvents.writingGraded(new WritingGraded(claimed.submissionId(), claimed.userId(), stars, gradedAt));
        log.info("Writing graded: submission={}, score={}, stars={}, issues={}, words={}, template v{}, model={}",
                claimed.submissionId(), score, stars, issues.size(), suggestions.size(),
                result.templateVersion(), result.model());
    }

    private List<IssueRecord> buildIssues(String text, List<Sentence> sentences, List<GradingResponse.Issue> rawIssues) {
        List<AiIssue> aiIssues = rawIssues.stream()
                .map(i -> new AiIssue(i.sentenceIndex(), i.original(), i.suggestion(), i.category(), i.severity(), i.explanationVi()))
                .toList();

        return WritingGrading.locate(text, sentences, aiIssues).stream()
                .filter(i -> isClean(i.suggestion()) && isClean(i.explanationVi()))
                .map(i -> new IssueRecord(ids.newId(), i))
                .toList();
    }

    private Map<String, Object> buildAiFeedback(GradingResponse response) {
        List<String> rewrites = safeList(response.rewrites()).stream()
                .filter(r -> r != null && !r.isBlank() && isClean(r))
                .toList();

        boolean commentClean = isClean(response.comment());
        Map<String, Object> aiFeedback = new LinkedHashMap<>();
        aiFeedback.put("comment", commentClean ? response.comment() : null);
        aiFeedback.put("rewrites", rewrites);
        if (!commentClean) {
            aiFeedback.put("comment_filtered", true);
        }
        return aiFeedback;
    }

    private int calculateStars(int score) {
        BandSetting[] bands = settings.requiredJson(STAR_BANDS_SETTING, BandSetting[].class);
        List<StarBand> starBands = Arrays.stream(bands)
                .map(b -> new StarBand(b.minScore(), b.stars()))
                .toList();
        return WritingGrading.stars(score, starBands);
    }

    private List<SuggestionToSave> selectWords(UUID userId,
                                               UserAccount learner,
                                               List<RepeatedWord> repeated,
                                               GradingResponse response) {
        List<String> words = safeList(response.vocabCandidates()).stream()
                .map(GradingResponse.VocabCandidate::word)
                .filter(w -> w != null && !w.isBlank())
                .distinct()
                .toList();

        Map<String, CatalogueWord> catalogue = new HashMap<>();
        vocabulary.findCurated(words).forEach((word, entry) ->
                catalogue.put(word, new CatalogueWord(entry.vocabId(), CefrLevel.parse(entry.cefrLevel()))));

        Set<String> inPool = reviewQueue.wordsInReviewPool(userId, words);
        Set<String> repeatedWords = repeated.stream().map(RepeatedWord::word).collect(Collectors.toSet());

        List<WorthLearningWords.Candidate> candidates = safeList(response.vocabCandidates()).stream()
                .filter(c -> isClean(c.meaningVi()))
                .map(c -> new WorthLearningWords.Candidate(c.learnerForm(), c.word(), c.reason(), c.meaningVi(), c.cefrLevel()))
                .toList();

        List<WorthLearningWords.Selected> selected = WorthLearningWords.select(
                candidates,
                new WorthLearningWords.Context(CefrLevel.parse(learner.cefrLevel()), repeatedWords, catalogue, inPool,
                        settings.requiredInt(VOCAB_MAX_SETTING)));

        LocalDate today = LocalDate.ofInstant(clock.now(), zoneOf(learner));
        List<SuggestionToSave> result = new ArrayList<>(selected.size());

        for (WorthLearningWords.Selected word : selected) {
            if (word.catalogueWord().isPresent()) {
                UUID vocabId = word.catalogueWord().get().vocabId();
                UUID cardId = reviewQueue.pushForReviewToday(userId, vocabId, today);
                result.add(new SuggestionToSave(ids.newId(), userId, word, STATUS_AUTO_ADDED, vocabId, cardId));
            } else {
                result.add(new SuggestionToSave(ids.newId(), userId, word, STATUS_SUGGESTED, null, null));
            }
        }
        return result;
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
            return DEFAULT_ZONE;
        }
    }

    private static <T> List<T> safeList(List<T> list) {
        return list == null ? Collections.emptyList() : list;
    }

    /** Setting entry for star.writing_bands. */
    record BandSetting(@JsonProperty("min_score") int minScore, int stars) {}
}