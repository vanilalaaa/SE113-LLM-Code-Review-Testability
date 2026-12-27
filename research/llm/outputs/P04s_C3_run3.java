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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** BR-14: embedding đề Writing khi Admin lưu/sửa, và tạo bù theo lô (EmbedMissingPromptsJob). */
@Service
public class P04s implements EmbedWritingPromptUseCase, BackfillPromptEmbeddingsUseCase {

    static final String MODEL_SETTING = "ai.model.embedding";
    static final String BATCH_SIZE_SETTING = "rag.embedding.backfill_batch_size";
    static final String PAUSE_SETTING = "rag.embedding.backfill_pause_ms";

    private static final Logger log = LoggerFactory.getLogger(P04s.class);

    private final WritingPromptVectorPort prompts;
    private final EmbeddingPort embedding;
    private final SettingsPort settings;
    private final ThreadSleepPacingAdapter pacingAdapter;
    private final Clock clock;

    public P04s(WritingPromptVectorPort prompts, EmbeddingPort embedding, SettingsPort settings) {
        this(prompts, embedding, settings, new ThreadSleepPacingAdapter(), Clock.systemUTC());
    }

    public P04s(WritingPromptVectorPort prompts, EmbeddingPort embedding, SettingsPort settings,
                ThreadSleepPacingAdapter pacingAdapter, Clock clock) {
        this.prompts = prompts;
        this.embedding = embedding;
        this.settings = settings;
        this.pacingAdapter = pacingAdapter;
        this.clock = clock;
    }

    @Override
    public PromptEmbedding embedForStorage(String promptText) {
        String model = settings.requiredString(MODEL_SETTING);
        return new PromptEmbedding(embedding.embed(promptText, TaskType.RETRIEVAL_DOCUMENT), model);
    }

    @Override
    public void reembed(UUID questionId) {
        String text = prompts.promptText(questionId)
                .orElseThrow(() -> new NotFoundException("PROMPT_NOT_FOUND", "Writing prompt not found", null));
        PromptEmbedding e = embedForStorage(text);
        try {
            prompts.storeEmbedding(questionId, e.vector(), e.model());
        } catch (Exception ex) {
            log.error("Failed to store embedding for question {}", questionId, ex);
        }
    }

    @Override
    public BackfillResult backfill() {
        Instant startedAt = clock.instant();
        String model = settings.requiredString(MODEL_SETTING);
        int batchSize = settings.requiredInt(BATCH_SIZE_SETTING);
        Duration pause = Duration.ofMillis(settings.requiredInt(PAUSE_SETTING));
        Set<UUID> attempted = new HashSet<>();
        BackfillProgress progress = new BackfillProgress();
        boolean first = true;

        while (true) {
            List<BackfillCandidate> batch = prompts.backfillCandidates(model, batchSize, attempted);
            if (batch.isEmpty()) {
                break;
            }
            if (!first) {
                pacingAdapter.pause(pause);
            }
            first = false;
            boolean rateLimited = processBatch(batch, model, attempted, progress);
            if (rateLimited) {
                return new BackfillResult(progress.reembedded, progress.activated, progress.failed, true);
            }
        }
        log.info("Prompt embedding backfill done at {}: reembedded={}, activated={}, failed={}",
                startedAt, progress.reembedded, progress.activated, progress.failed);
        return new BackfillResult(progress.reembedded, progress.activated, progress.failed, false);
    }

    private boolean processBatch(List<BackfillCandidate> batch, String model,
                                 Set<UUID> attempted, BackfillProgress progress) {
        for (BackfillCandidate c : batch) {
            attempted.add(c.questionId());
            float[] vector;
            try {
                vector = embedding.embed(c.questionText(), TaskType.RETRIEVAL_DOCUMENT);
            } catch (AiCallException e) {
                if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                    log.warn("Prompt embedding backfill stopped by rate limit: reembedded={}, activated={}",
                            progress.reembedded, progress.activated);
                    return true;
                }
                progress.failed++;
                log.warn("Prompt embedding failed: question={}, kind={}", c.questionId(), e.kind());
                continue;
            }
            saveCandidateEmbedding(c, vector, model, progress);
        }
        return false;
    }

    private void saveCandidateEmbedding(BackfillCandidate c, float[] vector, String model,
                                        BackfillProgress progress) {
        if (c.pendingActivation()) {
            progress.activated += prompts.storeEmbeddingAndActivate(c.questionId(), vector, model) ? 1 : 0;
        } else {
            progress.reembedded += prompts.storeEmbedding(c.questionId(), vector, model) ? 1 : 0;
        }
    }

    private static class BackfillProgress {
        int reembedded = 0;
        int activated = 0;
        int failed = 0;
    }
}