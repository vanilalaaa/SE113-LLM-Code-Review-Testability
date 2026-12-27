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
            log.warn("Failed to store reembedded prompt for question {}", questionId, ex);
        }
    }

    @Override
    public BackfillResult backfill() {
        Instant startedAt = clock.instant();
        String model = settings.requiredString(MODEL_SETTING);
        int batchSize = settings.requiredInt(BATCH_SIZE_SETTING);
        Duration pause = Duration.ofMillis(settings.requiredInt(PAUSE_SETTING));
        Set<UUID> attempted = new HashSet<>();
        BackfillStats stats = new BackfillStats();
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
            if (processBatch(batch, attempted, model, stats)) {
                return new BackfillResult(stats.reembedded, stats.activated, stats.failed, true);
            }
        }
        log.info("Prompt embedding backfill done at {}: reembedded={}, activated={}, failed={}",
                startedAt, stats.reembedded, stats.activated, stats.failed);
        return new BackfillResult(stats.reembedded, stats.activated, stats.failed, false);
    }

    private boolean processBatch(List<BackfillCandidate> batch, Set<UUID> attempted, String model, BackfillStats stats) {
        for (BackfillCandidate c : batch) {
            attempted.add(c.questionId());
            try {
                float[] vector = embedding.embed(c.questionText(), TaskType.RETRIEVAL_DOCUMENT);
                storeCandidateEmbedding(c, vector, model, stats);
            } catch (AiCallException e) {
                if (e.kind() == AiCallException.Kind.RATE_LIMITED) {
                    log.warn("Prompt embedding backfill stopped by rate limit: reembedded={}, activated={}",
                            stats.reembedded, stats.activated);
                    return true;
                }
                stats.failed++;
                log.warn("Prompt embedding failed: question={}, kind={}", c.questionId(), e.kind());
            }
        }
        return false;
    }

    private void storeCandidateEmbedding(BackfillCandidate c, float[] vector, String model, BackfillStats stats) {
        if (c.pendingActivation()) {
            stats.activated += prompts.storeEmbeddingAndActivate(c.questionId(), vector, model) ? 1 : 0;
        } else {
            stats.reembedded += prompts.storeEmbedding(c.questionId(), vector, model) ? 1 : 0;
        }
    }

    private static class BackfillStats {
        int reembedded = 0;
        int activated = 0;
        int failed = 0;
    }
}