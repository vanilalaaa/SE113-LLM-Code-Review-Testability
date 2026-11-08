package com.pela.identity.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Lab 3: Data-Driven Automated Testing for LockoutPolicy")
class LockoutPolicyParameterizedTest {

    private final LockoutPolicy policy = new LockoutPolicy(5, Duration.ofMinutes(15));

    @ParameterizedTest(name = "[{index}] Failed Attempts: {0}, Elapsed: {1}s -> Locked: {2}")
    @CsvFileSource(resources = "/se113/thinh/lockout_policy_cases.csv", numLinesToSkip = 1)
    @DisplayName("AT-SEC-01: Automated verification of lockout threshold boundaries via CSV dataset")
    void testLockoutPolicy_DataDriven(int failedAttempts, long secondsAgo, boolean expectedIsLocked) {
        Instant now = Instant.now();
        Instant lastFailedAt = now.minusSeconds(secondsAgo);
        LockoutPolicy.State state = policy.evaluate(failedAttempts, lastFailedAt, now);
        assertThat(state.isLocked()).isEqualTo(expectedIsLocked);
    }
}
