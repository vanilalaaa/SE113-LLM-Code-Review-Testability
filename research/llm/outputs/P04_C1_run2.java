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
 * BR-14: Embedding for Writing prompts upon Admin save/edit, and batch backfill (EmbedMissingPromptsJob).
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
            PacingPort pacing) {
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
        BackfillConfig config = loadBackfillConfig();
        BackfillTracker tracker = new BackfillTracker();
        Set<UUID> attempted = new HashSet<>();

        boolean isFirstBatch = true;
        while (true) {
            List<BackfillCandidate> batch = prompts.backfillCandidates(config.model(), config.batchSize(), attempted);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch) {
                pacing.pause(config.pauseDuration());
            }
            isFirstBatch = false;

            boolean rateLimited = processBatch(batch, config.model(), attempted, tracker);
            if (rateLimited) {
                log.warn("Prompt embedding backfill stopped by rate limit: {}", tracker);
                return tracker.toResult(true);
            }
        }

        log.info("Prompt embedding backfill completed successfully: {}", tracker);
        return tracker.toResult(false);
    }

    private boolean processBatch(
            List<BackfillCandidate> batch,
            String model,
            Set<UUID> attempted,
            BackfillTracker tracker) {
        for (BackfillCandidate candidate : batch) {
            attempted.add(candidate.questionId());

            float[] vector;
            try {
                vector = embedding.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
            } catch (AiCallException e) {
                if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                    return true; // Signals rate limit encountered
                }
                tracker.incrementFailed();
                log.warn("Prompt embedding failed for questionId={}: kind={}", candidate.questionId(), e.kind(), e);
                continue;
            }

            storeCandidateEmbedding(candidate, vector, model, tracker);
        }
        return false;
    }

    private void storeCandidateEmbedding(
            BackfillCandidate candidate,
            float[] vector,
            String model,
            BackfillTracker tracker) {
        if (candidate.pendingActivation()) {
            if (prompts.storeEmbeddingAndActivate(candidate.questionId(), vector, model)) {
                tracker.incrementActivated();
            }
        } else {
            if (prompts.storeEmbedding(candidate.questionId(), vector, model)) {
                tracker.incrementReembedded();
            }
        }
    }

    private BackfillConfig loadBackfillConfig() {
        return new BackfillConfig(
                settings.requiredString(MODEL_SETTING),
                settings.requiredInt(BATCH_SIZE_SETTING),
                Duration.ofMillis(settings.requiredInt(PAUSE_SETTING))
        );
    }

    // --- Helper Value Objects ---

    private record BackfillConfig(String model, int batchSize, Duration pauseDuration) {}

    private static final class BackfillTracker {
        private int reembedded;
        private int activated;
        private int failed;

        void incrementReembedded() {
            reembedded++;
        }

        void incrementActivated() {
            activated++;
        }

        void incrementFailed() {
            failed++;
        }

        BackfillResult toResult(boolean rateLimited) {
            return new BackfillResult(reembedded, activated, failed, rateLimited);
        }

        @Override
        public String toString() {
            return "reembedded=" + reembedded + ", activated=" + activated + ", failed=" + failed;
        }
    }
}