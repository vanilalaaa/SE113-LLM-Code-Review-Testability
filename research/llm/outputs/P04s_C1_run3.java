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
 * BR-14: Embeds writing prompts upon Admin create/update and supports batch backfilling.
 */
@Service
public class WritingPromptEmbeddingService implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    private static final Logger log = LoggerFactory.getLogger(WritingPromptEmbeddingService.class);

    static final String MODEL_SETTING = "ai.model.embedding";
    static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private final WritingPromptVectorPort promptVectorPort;
    private final EmbeddingPort embeddingPort;
    private final SettingsPort settingsPort;
    private final ThreadSleepPacingAdapter pacingAdapter;

    public WritingPromptEmbeddingService(
            WritingPromptVectorPort promptVectorPort,
            EmbeddingPort embeddingPort,
            SettingsPort settingsPort) {
        this(promptVectorPort, embeddingPort, settingsPort, new ThreadSleepPacingAdapter());
    }

    public WritingPromptEmbeddingService(
            WritingPromptVectorPort promptVectorPort,
            EmbeddingPort embeddingPort,
            SettingsPort settingsPort,
            ThreadSleepPacingAdapter pacingAdapter) {
        this.promptVectorPort = Objects.requireNonNull(promptVectorPort, "promptVectorPort must not be null");
        this.embeddingPort = Objects.requireNonNull(embeddingPort, "embeddingPort must not be null");
        this.settingsPort = Objects.requireNonNull(settingsPort, "settingsPort must not be null");
        this.pacingAdapter = Objects.requireNonNullElseGet(pacingAdapter, ThreadSleepPacingAdapter::new);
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

        PromptEmbedding promptEmbedding = embedForStorage(text);
        try {
            promptVectorPort.storeEmbedding(questionId, promptEmbedding.vector(), promptEmbedding.model());
        } catch (Exception ex) {
            log.error("Failed to store embedding for questionId: {}", questionId, ex);
            throw ex;
        }
    }

    @Override
    public BackfillResult backfill() {
        Instant startedAt = Instant.now();
        String model = settingsPort.requiredString(MODEL_SETTING);
        int batchSize = settingsPort.requiredInt(BATCH_SIZE_SETTING);
        Duration pauseDuration = Duration.ofMillis(settingsPort.requiredInt(PAUSE_SETTING));

        Set<UUID> attemptedQuestionIds = new HashSet<>();
        int reembedded = 0;
        int activated = 0;
        int failed = 0;
        boolean isFirstBatch = true;

        while (true) {
            List<BackfillCandidate> batch = promptVectorPort.backfillCandidates(model, batchSize, attemptedQuestionIds);
            if (batch.isEmpty()) {
                break;
            }

            if (!isFirstBatch && !pauseDuration.isZero() && !pauseDuration.isNegative()) {
                pacingAdapter.pause(pauseDuration);
            }
            isFirstBatch = false;

            for (BackfillCandidate candidate : batch) {
                attemptedQuestionIds.add(candidate.questionId());

                float[] vector;
                try {
                    vector = embeddingPort.embed(candidate.questionText(), TaskType.RETRIEVAL_DOCUMENT);
                } catch (AiCallException e) {
                    if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                        log.warn("Prompt embedding backfill stopped due to rate limiting: reembedded={}, activated={}, failed={}",
                                reembedded, activated, failed);
                        return new BackfillResult(reembedded, activated, failed, true);
                    }
                    failed++;
                    log.warn("Prompt embedding failed for questionId={}: kind={}", candidate.questionId(), e.kind());
                    continue;
                }

                if (candidate.pendingActivation()) {
                    activated += promptVectorPort.storeEmbeddingAndActivate(candidate.questionId(), vector, model) ? 1 : 0;
                } else {
                    reembedded += promptVectorPort.storeEmbedding(candidate.questionId(), vector, model) ? 1 : 0;
                }
            }
        }

        Duration elapsed = Duration.between(startedAt, Instant.now());
        log.info("Prompt embedding backfill completed in {}ms: reembedded={}, activated={}, failed={}",
                elapsed.toMillis(), reembedded, activated, failed);

        return new BackfillResult(reembedded, activated, failed, false);
    }
}