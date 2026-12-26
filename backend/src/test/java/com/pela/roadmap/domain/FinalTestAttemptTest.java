package com.pela.roadmap.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.pela.shared.domain.assessment.AttemptStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** BR-20: lượt làm chỉ còn mở khi đang làm và chưa tới hạn nộp. */
class FinalTestAttemptTest {

    private static final Instant DEADLINE = Instant.parse("2026-12-26T03:00:00Z");

    private static FinalTestAttempt attempt(AttemptStatus status) {
        return new FinalTestAttempt(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), 1, 1, status, List.of(),
                DEADLINE.minusSeconds(1200), DEADLINE, null, null, null);
    }

    @Test
    void isOpenOnlyBeforeTheDeadline() {
        FinalTestAttempt running = attempt(AttemptStatus.IN_PROGRESS);
        assertThat(running.isOpenAt(DEADLINE.minusMillis(1))).isTrue();
        assertThat(running.isOpenAt(DEADLINE)).isFalse();
        assertThat(running.isFinished()).isFalse();
    }

    @Test
    void anyOtherStatusIsFinishedAndNeverOpen() {
        for (AttemptStatus status : AttemptStatus.values()) {
            if (status != AttemptStatus.IN_PROGRESS) {
                assertThat(attempt(status).isOpenAt(DEADLINE.minusSeconds(1))).as(status.name()).isFalse();
                assertThat(attempt(status).isFinished()).as(status.name()).isTrue();
            }
        }
    }
}
