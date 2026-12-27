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
 * BR-14: Embedding writing prompts upon creation/update by admin,
 * and batch backfilling missing embeddings (EmbedMissingPromptsJob).
 */
@Service
public class PromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    private static final Logger log = LoggerFactory.getLogger(PromptEmbeddingService.class);

    static final String MODEL_SETTING = "ai.model.embedding";
    static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private final WritingPromptVectorPort prompts;
    private final EmbeddingPort embedding;
    private final SettingsPort settings;
    private final PacingPort pacing;

    public PromptEmbeddingService(
            WritingPromptVectorPort prompts,
            EmbeddingPort embedding,
            SettingsPort settings,
            PacingPort pacing
    ) {
        this.prompts = Objects.requireNonNull(prompts, "prompts port must not be null");
        this.embedding = Objects.requireNonNull(embedding, "embedding port must not be null");
        this.settings = Objects.requireNonNull(settings, "settings port must not be null");
        this.pacing = Objects.requireNonNull(pacing, "pacing port must not be null");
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
        BackfillProgress progress = new BackfillProgress();
        boolean isFirstBatch = true;

        while (true) {
            List<BackfillCandidate> batch = prompts.backfillCandidates(model, batchSize, attempted);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch) {
                pacing.pause(pause);
            }
            isFirstBatch = false;

            boolean shouldHalt = processBatch(batch, model, attempted, progress);
            if (shouldHalt) {
                break;
            }
        }

        log.info("Prompt embedding backfill done: reembedded={}, activated={}, failed={}, rateLimited={}",
                progress.reembedded, progress.activated, progress.failed, progress.rateLimited);

        return progress.toResult();
    }

    /**
     * Processes a single batch of candidates.
     *
     * @return true if processing was stopped early (e.g., due to rate limiting), false otherwise.
     */
    private boolean processBatch(
            List<BackfillCandidate> batch,
            String model,
            Set<UUID> attempted,
            BackfillProgress progress
    ) {
        for (BackfillCandidate candidate : batch) {
            attempted.add(candidate.questionId());

            try {
                float[] vector = embedding.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
                persistCandidateEmbedding(candidate, vector, model, progress);
            } catch (AiCallException e) {
                if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                    log.warn("Prompt embedding backfill stopped by rate limit: reembedded={}, activated={}",
                            progress.reembedded, progress.activated);
                    progress.markRateLimited();
                    return true;
                }

                progress.incrementFailed();
                log.warn("Prompt embedding failed: question={}, kind={}", candidate.questionId(), e.kind(), e);
            }
        }
        return false;
    }

    private void persistCandidateEmbedding(
            BackfillCandidate candidate,
            float[] vector,
            String model,
            BackfillProgress progress
    ) {
        UUID questionId = candidate.questionId();
        if (candidate.pendingActivation()) {
            if (prompts.storeEmbeddingAndActivate(questionId, vector, model)) {
                progress.incrementActivated();
            }
        } else {
            if (prompts.storeEmbedding(questionId, vector, model)) {
                progress.incrementReembedded();
            }
        }
    }

    /**
     * Mutable progress tracker for internal backfill execution.
     */
    private static final class BackfillProgress {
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

        BackfillResult toResult() {
            return new BackfillResult(reembedded, activated, failed, rateLimited);
        }
    }
}