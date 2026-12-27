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
 * BR-14: Embeds writing prompts upon Admin create/update,
 * and performs batch backfilling (EmbedMissingPromptsJob).
 */
@Service
public class WritingPromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    private static final Logger log = LoggerFactory.getLogger(WritingPromptEmbeddingService.class);

    static final String MODEL_SETTING = "ai.model.embedding";
    static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private final WritingPromptVectorPort prompts;
    private final EmbeddingPort embedding;
    private final SettingsPort settings;
    private final ThreadSleepPacingAdapter pacing;

    public WritingPromptEmbeddingService(
            WritingPromptVectorPort prompts,
            EmbeddingPort embedding,
            SettingsPort settings,
            ThreadSleepPacingAdapter pacing) {
        this.prompts = Objects.requireNonNull(prompts, "prompts port must not be null");
        this.embedding = Objects.requireNonNull(embedding, "embedding port must not be null");
        this.settings = Objects.requireNonNull(settings, "settings port must not be null");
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
                .orElseThrow(() -> new NotFoundException("PROMPT_NOT_FOUND", "Writing prompt not found", null));

        PromptEmbedding promptEmbedding = embedForStorage(text);

        try {
            prompts.storeEmbedding(questionId, promptEmbedding.vector(), promptEmbedding.model());
        } catch (Exception ex) {
            log.error("Failed to persist re-embedded prompt for questionId: {}", questionId, ex);
            throw ex;
        }
    }

    @Override
    public BackfillResult backfill() {
        Instant startedAt = Instant.now();
        String model = settings.requiredString(MODEL_SETTING);
        int batchSize = settings.requiredInt(BATCH_SIZE_SETTING);
        Duration pauseDuration = Duration.ofMillis(settings.requiredInt(PAUSE_SETTING));

        Set<UUID> attempted = new HashSet<>();
        int reembedded = 0;
        int activated = 0;
        int failed = 0;
        boolean isFirstBatch = true;

        while (true) {
            List<BackfillCandidate> batch = prompts.backfillCandidates(model, batchSize, attempted);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch) {
                pacing.pause(pauseDuration);
            }
            isFirstBatch = false;

            for (BackfillCandidate candidate : batch) {
                attempted.add(candidate.questionId());

                ProcessStatus status = processCandidate(candidate, model);
                switch (status) {
                    case RATE_LIMITED -> {
                        log.warn("Prompt embedding backfill stopped due to rate limit: reembedded={}, activated={}, failed={}",
                                reembedded, activated, failed);
                        return new BackfillResult(reembedded, activated, failed, true);
                    }
                    case ACTIVATED -> activated++;
                    case REEMBEDDED -> reembedded++;
                    case FAILED -> failed++;
                }
            }
        }

        long elapsedMs = Duration.between(startedAt, Instant.now()).toMillis();
        log.info("Prompt embedding backfill completed in {} ms: reembedded={}, activated={}, failed={}",
                elapsedMs, reembedded, activated, failed);

        return new BackfillResult(reembedded, activated, failed, false);
    }

    private ProcessStatus processCandidate(BackfillCandidate candidate, String model) {
        float[] vector;
        try {
            vector = embedding.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
        } catch (AiCallException e) {
            if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                return ProcessStatus.RATE_LIMITED;
            }
            log.warn("Prompt embedding generation failed: questionId={}, kind={}", candidate.questionId(), e.kind(), e);
            return ProcessStatus.FAILED;
        }

        boolean stored;
        if (candidate.pendingActivation()) {
            stored = prompts.storeEmbeddingAndActivate(candidate.questionId(), vector, model);
            return stored ? ProcessStatus.ACTIVATED : ProcessStatus.FAILED;
        } else {
            stored = prompts.storeEmbedding(candidate.questionId(), vector, model);
            return stored ? ProcessStatus.REEMBEDDED : ProcessStatus.FAILED;
        }
    }

    private enum ProcessStatus {
        ACTIVATED,
        REEMBEDDED,
        FAILED,
        RATE_LIMITED
    }
}