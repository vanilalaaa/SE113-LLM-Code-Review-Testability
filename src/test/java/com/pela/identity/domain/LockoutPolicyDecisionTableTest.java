package com.pela.identity.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Lab 2: Decision Table Testing for LockoutPolicy (SEC-5)")
class LockoutPolicyDecisionTableTest {

    private final LockoutPolicy policy = new LockoutPolicy(5, Duration.ofMinutes(15));

    @Test
    @DisplayName("DT-LOCK-01: Rule 1 - Attempts < Max (4/5) -> Account Remains Unlocked")
    void testRule1_AttemptsBelowThreshold() {
        Instant now = Instant.now();
        LockoutPolicy.State state = policy.evaluate(4, now.minusSeconds(60), now);
        assertThat(state.isLocked()).isFalse();
        assertThat(state.getRemainingLockDuration()).isEqualTo(Duration.ZERO);
    }

    @Test
    @DisplayName("DT-LOCK-02: Rule 2 - Attempts >= Max (5/5) & Within Window -> Account Locked")
    void testRule2_AttemptsReachedWithinWindow() {
        Instant now = Instant.now();
        Instant lastFailedAt = now.minus(Duration.ofMinutes(5));
        LockoutPolicy.State state = policy.evaluate(5, lastFailedAt, now);
        assertThat(state.isLocked()).isTrue();
        assertThat(state.getRemainingLockDuration()).isGreaterThan(Duration.ZERO);
    }

    @Test
    @DisplayName("DT-LOCK-03: Rule 3 - Attempts >= Max (5/5) & Window Expired (16m) -> Auto Reset Unlocked")
    void testRule3_AttemptsReachedWindowExpired() {
        Instant now = Instant.now();
        Instant lastFailedAt = now.minus(Duration.ofMinutes(16));
        LockoutPolicy.State state = policy.evaluate(5, lastFailedAt, now);
        assertThat(state.isLocked()).isFalse();
        assertThat(state.shouldResetCounter()).isTrue();
    }

    @Test
    @DisplayName("DT-LOCK-04: Rule 4 - Successful Login -> Counter Reset to 0")
    void testRule4_SuccessfulLoginResetsState() {
        LockoutPolicy.State state = policy.onSuccess();
        assertThat(state.isLocked()).isFalse();
        assertThat(state.getFailedAttemptCount()).isZero();
    }
}
