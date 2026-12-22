package com.pela.rag.application.usecase;

import com.pela.rag.application.port.in.BackfillPromptEmbeddingsUseCase;
import com.pela.rag.application.port.in.EmbedWritingPromptUseCase;
import com.pela.rag.application.port.out.PacingPort;
import com.pela.rag.application.port.out.WritingPromptVectorPort;
import com.pela.rag.application.port.out.WritingPromptVectorPort.BackfillCandidate;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.EmbeddingPort;
import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.domain.exception.NotFoundException;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * BR-14: Embeds writing prompts upon Admin create/update, and performs batch backfilling.
 */
@Service
public class PromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    static final String MODEL_SETTING = "ai.model.embedding";
    static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private static final Logger log = LoggerFactory.getLogger(PromptEmbeddingService.class);

    private final WritingPromptVectorPort prompts;
    private final EmbeddingPort embedding;
    private final SettingsPort settings;
    private final PacingPort pacing;

    public PromptEmbeddingService(
            WritingPromptVectorPort prompts,
            EmbeddingPort embedding,
            SettingsPort settings,
            PacingPort pacing) {
        this.prompts = Objects.requireNonNull(prompts, "prompts must not be null");
        this.embedding = Objects.requireNonNull(embedding, "embedding must not be null");
        this.settings = Objects.requireNonNull(settings, "settings must not be null");
        this.pacing = Objects.requireNonNull(pacing, "pacing must not be null");
    }

    @Override
    public PromptEmbedding embedForStorage(String promptText) {
        Objects.requireNonNull(promptText, "promptText must not be null");
        String model = settings.requiredString(MODEL_SETTING);
        float[] vector = embedding.embed(promptText, TaskType.RETRIEVAL_DOCUMENT);
        return new PromptEmbedding(vector, model);
    }

    @Override
    public void reembed(UUID questionId) {
        Objects.requireNonNull(questionId, "questionId must not be null");
        String text = prompts.promptText(questionId)
                .orElseThrow(() -> new NotFoundException("PROMPT_NOT_FOUND", "Writing prompt not found: " + questionId, null));

        PromptEmbedding promptEmbedding = embedForStorage(text);
        prompts.storeEmbedding(questionId, promptEmbedding.vector(), promptEmbedding.model());
    }

    @Override
    public BackfillResult backfill() {
        String model = settings.requiredString(MODEL_SETTING);
        int batchSize = settings.requiredInt(BATCH_SIZE_SETTING);
        Duration pause = Duration.ofMillis(settings.requiredInt(PAUSE_SETTING));

        Set<UUID> attempted = new HashSet<>();
        BackfillStats stats = new BackfillStats();
        boolean isFirstBatch = true;

        while (!stats.isRateLimited()) {
            List<BackfillCandidate> batch = prompts.backfillCandidates(model, batchSize, attempted);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch) {
                pacing.pause(pause);
            }
            isFirstBatch = false;

            for (BackfillCandidate candidate : batch) {
                attempted.add(candidate.questionId());
                boolean shouldContinue = processCandidate(candidate, model, stats);
                if (!shouldContinue) {
                    break;
                }
            }
        }

        if (!stats.isRateLimited()) {
            log.info("Prompt embedding backfill done: reembedded={}, activated={}, failed={}",
                    stats.reembedded, stats.activated, stats.failed);
        }

        return stats.toResult();
    }

    /**
     * Processes a single candidate. Returns {@code false} if execution must halt (e.g. rate limit).
     */
    private boolean processCandidate(BackfillCandidate candidate, String model, BackfillStats stats) {
        float[] vector;
        try {
            vector = embedding.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
        } catch (AiCallException e) {
            if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                log.warn("Prompt embedding backfill stopped by rate limit: reembedded={}, activated={}",
                        stats.reembedded, stats.activated);
                stats.markRateLimited();
                return false;
            }
            stats.incrementFailed();
            log.warn("Prompt embedding failed: question={}, kind={}", candidate.questionId(), e.kind(), e);
            return true;
        }

        persistEmbedding(candidate, vector, model, stats);
        return true;
    }

    private void persistEmbedding(BackfillCandidate candidate, float[] vector, String model, BackfillStats stats) {
        if (candidate.pendingActivation()) {
            if (prompts.storeEmbeddingAndActivate(candidate.questionId(), vector, model)) {
                stats.incrementActivated();
            }
        } else {
            if (prompts.storeEmbedding(candidate.questionId(), vector, model)) {
                stats.incrementReembedded();
            }
        }
    }

    /**
     * Internal accumulator to track progress during a backfill run.
     */
    private static final class BackfillStats {
        private int reembedded;
        private int activated;
        private int failed;
        private boolean rateLimited;

        void incrementReembedded() {
            this.reembedded++;
        }

        void incrementActivated() {
            this.activated++;
        }

        void incrementFailed() {
            this.failed++;
        }

        void markRateLimited() {
            this.rateLimited = true;
        }

        boolean isRateLimited() {
            return rateLimited;
        }

        BackfillResult toResult() {
            return new BackfillResult(reembedded, activated, failed, rateLimited);
        }
    }
}