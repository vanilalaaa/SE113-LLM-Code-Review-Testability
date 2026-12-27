package com.pela.rag.application.usecase;

import com.pela.rag.adapter.out.pacing.ThreadSleepPacingAdapter;
import com.pela.rag.application.port.in.BackfillPromptEmbeddingsUseCase;
import com.pela.rag.application.port.in.EmbedWritingPromptUseCase;
import com.pela.rag.application.port.out.WritingPromptVectorPort;
import com.pela.rag.application.port.out.WritingPromptVectorPort.BackfillCandidate;
import com.pela.shared.application.port.out.AiCallException;
import com.pela.shared.application.port.out.EmbeddingPort;
import com.pela.shared.application.port.out.EmbeddingPort.TaskType;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.domain.exception.NotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * BR-14: Embedding writing prompts upon Admin create/update,
 * and bulk backfilling missing embeddings (EmbedMissingPromptsJob).
 */
@Service
public class WritingPromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    private static final Logger log = LoggerFactory.getLogger(WritingPromptEmbeddingService.class);

    private static final String MODEL_SETTING = "ai.model.embedding";
    private static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    private static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private final WritingPromptVectorPort promptVectorPort;
    private final EmbeddingPort embeddingPort;
    private final SettingsPort settingsPort;
    private final ThreadSleepPacingAdapter pacingAdapter;

    public WritingPromptEmbeddingService(
            WritingPromptVectorPort promptVectorPort,
            EmbeddingPort embeddingPort,
            SettingsPort settingsPort,
            ThreadSleepPacingAdapter pacingAdapter) {
        this.promptVectorPort = Objects.requireNonNull(promptVectorPort, "promptVectorPort must not be null");
        this.embeddingPort = Objects.requireNonNull(embeddingPort, "embeddingPort must not be null");
        this.settingsPort = Objects.requireNonNull(settingsPort, "settingsPort must not be null");
        this.pacingAdapter = Objects.requireNonNull(pacingAdapter, "pacingAdapter must not be null");
    }

    /**
     * Fallback constructor for backward compatibility and environments 
     * where the pacing adapter is not managed as a Spring bean.
     */
    public WritingPromptEmbeddingService(
            WritingPromptVectorPort promptVectorPort,
            EmbeddingPort embeddingPort,
            SettingsPort settingsPort) {
        this(promptVectorPort, embeddingPort, settingsPort, new ThreadSleepPacingAdapter());
    }

    @Override
    public PromptEmbedding embedForStorage(String promptText) {
        Objects.requireNonNull(promptText, "promptText must not be null");
        String model = settingsPort.requiredString(MODEL_SETTING);
        float[] vector = embeddingPort.embed(promptText, TaskType.RETRIEVAL_DOCUMENT);
        return new PromptEmbedding(vector, model);
    }

    @Override
    public void reembed(UUID questionId) {
        Objects.requireNonNull(questionId, "questionId must not be null");

        String text = promptVectorPort.promptText(questionId)
                .orElseThrow(() -> new NotFoundException("PROMPT_NOT_FOUND", "Writing prompt not found", null));

        PromptEmbedding embedding = embedForStorage(text);
        try {
            promptVectorPort.storeEmbedding(questionId, embedding.vector(), embedding.model());
        } catch (Exception ex) {
            log.error("Failed to store re-embedded vector for questionId={}", questionId, ex);
            throw ex;
        }
    }

    @Override
    public BackfillResult backfill() {
        Instant startedAt = Instant.now();
        String model = settingsPort.requiredString(MODEL_SETTING);
        int batchSize = settingsPort.requiredInt(BATCH_SIZE_SETTING);
        Duration pause = Duration.ofMillis(settingsPort.requiredInt(PAUSE_SETTING));

        Set<UUID> attempted = new HashSet<>();
        BackfillAccumulator accumulator = new BackfillAccumulator();
        boolean isFirstBatch = true;

        while (true) {
            List<BackfillCandidate> batch = promptVectorPort.backfillCandidates(model, batchSize, attempted);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch) {
                pacingAdapter.pause(pause);
            }
            isFirstBatch = false;

            boolean rateLimited = processBatch(batch, model, attempted, accumulator);
            if (rateLimited) {
                log.warn("Prompt embedding backfill stopped due to rate limiting: reembedded={}, activated={}, failed={}",
                        accumulator.reembedded, accumulator.activated, accumulator.failed);
                return accumulator.toResult(true);
            }
        }

        Duration elapsed = Duration.between(startedAt, Instant.now());
        log.info("Prompt embedding backfill completed in {}ms: reembedded={}, activated={}, failed={}",
                elapsed.toMillis(), accumulator.reembedded, accumulator.activated, accumulator.failed);

        return accumulator.toResult(false);
    }

    private boolean processBatch(
            List<BackfillCandidate> batch,
            String model,
            Set<UUID> attempted,
            BackfillAccumulator accumulator) {

        for (BackfillCandidate candidate : batch) {
            attempted.add(candidate.questionId());

            float[] vector;
            try {
                vector = embeddingPort.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
            } catch (AiCallException e) {
                if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                    return true; // Signal rate limit hit
                }
                accumulator.failed++;
                log.warn("Prompt embedding failed for questionId={}, kind={}", candidate.questionId(), e.kind(), e);
                continue;
            }

            saveCandidateEmbedding(candidate, vector, model, accumulator);
        }
        return false;
    }

    private void saveCandidateEmbedding(
            BackfillCandidate candidate,
            float[] vector,
            String model,
            BackfillAccumulator accumulator) {

        if (candidate.pendingActivation()) {
            boolean success = promptVectorPort.storeEmbeddingAndActivate(candidate.questionId(), vector, model);
            if (success) {
                accumulator.activated++;
            }
        } else {
            boolean success = promptVectorPort.storeEmbedding(candidate.questionId(), vector, model);
            if (success) {
                accumulator.reembedded++;
            }
        }
    }

    /**
     * Mutable helper to accumulate backfill operation statistics.
     */
    private static class BackfillAccumulator {
        int reembedded = 0;
        int activated = 0;
        int failed = 0;

        BackfillResult toResult(boolean rateLimited) {
            return new BackfillResult(reembedded, activated, failed, rateLimited);
        }
    }
}