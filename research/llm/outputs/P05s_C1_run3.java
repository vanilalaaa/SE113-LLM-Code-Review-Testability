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
import com.pela.writing.domain.WorthLearningWords.Candidate;
import com.pela.writing.domain.WorthLearningWords.CatalogueWord;
import com.pela.writing.domain.WorthLearningWords.Context;
import com.pela.writing.domain.WritingGrading;
import com.pela.writing.domain.WritingGrading.AiIssue;
import com.pela.writing.domain.WritingGrading.CriterionScores;
import com.pela.writing.domain.WritingGrading.LocatedIssue;
import com.pela.writing.domain.WritingGrading.StarBand;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.zone.ZoneRulesException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * UC-23: Grades submissions using heuristic rules + single LLM call (with 1 retry on transient failure),
 * filters generated content, stores score/stars, and pushes recommended vocabulary into SRS review queue (BR-9).
 */
@Service
public class GradeWritingService implements GradeWritingUseCase {

    private static final Logger log = LoggerFactory.getLogger(GradeWritingService.class);

    private static final ZoneId DEFAULT_ZONE_ID = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String TEMPLATE = "writing_grading";
    private static final String TIMEOUT_SETTING = "ai.grading_timeout_ms";
    private static final String MAX_ATTEMPTS_SETTING = "writing.grading_max_attempts";
    private static final String RETRY_DELAY_SETTING = "writing.grading_retry_delay_minutes";
    private static final String REPETITION_SETTING = "writing.repetition_min_count";
    private static final String VOCAB_MAX_SETTING = "writing.vocab_suggestions_max";
    private static final String STAR_BANDS_SETTING = "star.writing_bands";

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

    public GradeWritingService(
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
        Instant lockUntil = now.plus(timeout.multipliedBy(2)).plusSeconds(60);

        Optional<Claimed> claimedOpt = submissions.claim(submissionId, now, lockUntil);
        if (claimedOpt.isEmpty()) {
            return;
        }

        Claimed claimed = claimedOpt.get();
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
            log.error("Writing grading error: submission={}", claimed.submissionId(), e);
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
            log.debug("LLM call failed once, retrying...", first);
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

    private Map<String, String> buildPromptVariables(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated) {

        BankPrompt prompt = claimed.promptQuestionId() != null
                ? prompts.activePrompt(claimed.promptQuestionId()).orElse(null)
                : null;

        int min = prompt != null && prompt.minWords() != null
                ? Math.max(WritingSubmissionService.MIN_WORDS, prompt.minWords())
                : WritingSubmissionService.MIN_WORDS;
        int max = prompt != null && prompt.maxWords() != null
                ? Math.min(WritingSubmissionService.MAX_WORDS, prompt.maxWords())
                : WritingSubmissionService.MAX_WORDS;

        Map<String, String> vars = new HashMap<>();
        vars.put("level", learner.cefrLevel() == null ? "unknown (assume A2)" : learner.cefrLevel());
        vars.put("prompt_text", claimed.promptText() == null ? "(free writing, no prompt)" : claimed.promptText());
        vars.put("scoring_note", prompt == null || prompt.rubricHint() == null ? "(none)" : prompt.rubricHint());
        vars.put("min_words", String.valueOf(min));
        vars.put("max_words", String.valueOf(max));
        vars.put("word_count", String.valueOf(claimed.wordCount()));
        vars.put("numbered_sentences", sentences.stream()
                .map(s -> "[" + s.index() + "] " + s.text())
                .collect(Collectors.joining("\n")));
        vars.put("repeated_words", repeated.isEmpty() ? "(none)" : repeated.stream()
                .map(r -> r.word() + " (" + r.count() + "x)")
                .collect(Collectors.joining(", ")));

        return vars;
    }

    private void saveResult(
            Claimed claimed,
            UserAccount learner,
            List<Sentence> sentences,
            List<RepeatedWord> repeated,
            LlmResult<GradingResponse> result) {

        GradingResponse response = result.value();
        String text = claimed.text();

        List<LocatedIssue> located = WritingGrading.locate(text, sentences, response.issues().stream()
                .map(i -> new AiIssue(i.sentenceIndex(), i.original(), i.suggestion(), i.category(), i.severity(), i.explanationVi()))
                .toList());

        List<IssueRecord> issues = located.stream()
                .filter(i -> isClean(i.suggestion()) && isClean(i.explanationVi()))
                .map(i -> new IssueRecord(ids.newId(), i))
                .toList();

        List<String> rewrites = response.rewrites().stream()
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
        int stars = WritingGrading.stars(score, loadStarBands());

        List<SuggestionToSave> suggestions = selectWords(claimed.userId(), learner, repeated, response);

        Map<String, Object> aiFeedback = new LinkedHashMap<>();
        aiFeedback.put("comment", commentClean ? response.comment() : null);
        aiFeedback.put("rewrites", rewrites);
        if (!commentClean) {
            aiFeedback.put("comment_filtered", true);
        }

        Instant gradedAt = clock.now();
        boolean saved = submissions.saveGraded(new GradedSubmission(
                claimed.submissionId(), score, criteria, stars, aiFeedback,
                result.templateVersion(), result.model(), gradedAt, issues, suggestions));

        if (!saved) {
            log.warn("Failed to save graded submission: {}", claimed.submissionId());
            return;
        }

        gradedEvents.writingGraded(new WritingGraded(claimed.submissionId(), claimed.userId(), stars, gradedAt));
        log.info("Writing graded successfully: submission={}, score={}, stars={}", claimed.submissionId(), score, stars);
    }

    private List<StarBand> loadStarBands() {
        return Arrays.stream(settings.requiredJson(STAR_BANDS_SETTING, BandSetting[].class))
                .map(b -> new StarBand(b.minScore(), b.stars()))
                .toList();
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
        Set<String> repeatedWords = repeated.stream().map(RepeatedWord::word).collect(Collectors.toSet());

        List<Candidate> candidates = response.vocabCandidates().stream()
                .filter(c -> isClean(c.meaningVi()))
                .map(c -> new Candidate(c.learnerForm(), c.word(), c.reason(), c.meaningVi(), c.cefrLevel()))
                .toList();

        Context context = new Context(
                CefrLevel.parse(learner.cefrLevel()),
                repeatedWords,
                catalogue,
                inPool,
                settings.requiredInt(VOCAB_MAX_SETTING)
        );

        List<WorthLearningWords.Selected> selected = WorthLearningWords.select(candidates, context);
        LocalDate today = LocalDate.ofInstant(clock.now(), zoneOf(learner));

        return selected.stream()
                .map(word -> buildSuggestion(userId, today, word))
                .toList();
    }

    private SuggestionToSave buildSuggestion(UUID userId, LocalDate today, WorthLearningWords.Selected word) {
        if (word.catalogueWord().isPresent()) {
            UUID vocabId = word.catalogueWord().get().vocabId();
            UUID cardId = tryPushForReview(userId, vocabId, today);
            return new SuggestionToSave(ids.newId(), userId, word, "auto_added", vocabId, cardId);
        }
        return new SuggestionToSave(ids.newId(), userId, word, "suggested", null, null);
    }

    private UUID tryPushForReview(UUID userId, UUID vocabId, LocalDate today) {
        try {
            return reviewQueue.pushForReviewToday(userId, vocabId, today);
        } catch (Exception e) {
            log.error("Failed to push vocab {} to review queue for user {}", vocabId, userId, e);
            return null;
        }
    }

    private boolean isClean(String text) {
        return text == null || text.isBlank() || contentFilter.check(text).allowed();
    }

    private static ZoneId zoneOf(UserAccount learner) {
        if (learner == null || learner.timezone() == null || learner.timezone().isBlank()) {
            return DEFAULT_ZONE_ID;
        }
        try {
            return ZoneId.of(learner.timezone());
        } catch (ZoneRulesException | IllegalArgumentException e) {
            log.warn("Invalid timezone '{}' for learner, falling back to default.", learner.timezone());
            return DEFAULT_ZONE_ID;
        }
    }

    record BandSetting(@JsonProperty("min_score") int minScore, int stars) {}
}