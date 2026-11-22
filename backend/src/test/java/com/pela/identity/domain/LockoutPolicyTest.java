package com.pela.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

class LockoutPolicyTest {

    private static final Instant T0 = Instant.parse("2026-11-01T08:00:00Z");

    /** now dùng cho các UT-AUTH-24..39 */
    private static final Instant NOW = Instant.parse("2026-11-10T08:00:00Z");

    private final LockoutPolicy policy = new LockoutPolicy(5, Duration.ofMinutes(15), Duration.ofMinutes(15));

    // ─── UT-AUTH-23 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-23: failure while locked keeps existing lock state")
    void failureWhileLockedKeepsLock() {
        LoginState locked = new LoginState(0, null, T0.plusSeconds(300));

        assertThat(policy.onFailure(locked, T0)).isEqualTo(locked);
    }

    // ─── UT-AUTH-24 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-24: lock expired exactly at now → treated as unlocked, starts new failure window (1, now, null)")
    void lockExpiredExactlyAtNowStartsNewWindow() {
        // lockedUntil = now → isLockedAt(now) = now.isBefore(now) = false → not locked
        LoginState state = new LoginState(0, null, NOW);

        LoginState result = policy.onFailure(state, NOW);

        assertThat(result.failedCount()).isEqualTo(1);
        assertThat(result.windowStartedAt()).isEqualTo(NOW);
        assertThat(result.lockedUntil()).isNull();
    }

    // ─── UT-AUTH-25 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-25: fifth failure within window locks for 15 minutes")
    void fifthFailureWithinWindowLocksFor15Minutes() {
        LoginState state = LoginState.CLEAN;
        for (int i = 0; i < 4; i++) {
            state = policy.onFailure(state, T0.plusSeconds(60L * i));
        }
        assertThat(state.failedCount()).isEqualTo(4);
        assertThat(state.windowStartedAt()).isEqualTo(T0);
        assertThat(state.lockedUntil()).isNull();

        Instant fifth = T0.plusSeconds(600);
        state = policy.onFailure(state, fifth);

        assertThat(state.lockedUntil()).isEqualTo(fifth.plus(Duration.ofMinutes(15)));
        assertThat(state.failedCount()).isZero();
        assertThat(state.isLockedAt(fifth.plusSeconds(899))).isTrue();
        assertThat(state.isLockedAt(fifth.plusSeconds(900))).isFalse();
    }

    // ─── UT-AUTH-26 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-26: failure after window boundary starts new count of 1")
    void failureAfterWindowStartsNewCount() {
        LoginState state = LoginState.CLEAN;
        for (int i = 0; i < 4; i++) {
            state = policy.onFailure(state, T0);
        }

        state = policy.onFailure(state, T0.plus(Duration.ofMinutes(15)));

        assertThat(state.failedCount()).isEqualTo(1);
        assertThat(state.windowStartedAt()).isEqualTo(T0.plus(Duration.ofMinutes(15)));
        assertThat(state.lockedUntil()).isNull();
    }

    // ─── UT-AUTH-27 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-27: 4th failure within window → (4, windowStart, null), no lock yet")
    void fourthFailureWithinWindowDoesNotLock() {
        // state(3, now-10m, null) → windowOpen (now < (now-10m)+15m = now+5m) → failures=4
        Instant windowStart = NOW.minus(Duration.ofMinutes(10));
        LoginState state = new LoginState(3, windowStart, null);

        LoginState result = policy.onFailure(state, NOW);

        assertThat(result.failedCount()).isEqualTo(4);
        assertThat(result.windowStartedAt()).isEqualTo(windowStart);
        assertThat(result.lockedUntil()).isNull();
    }

    // ─── UT-AUTH-28 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-28: 5th failure at last second of window (now-14m59s) → lock triggered, lockedUntil = now+15m")
    void fifthFailureAtLastSecondOfWindowLocks() {
        // state(4, now-14m59s, null) → windowOpen: now < (now-14m59s)+15m = now+1s → true → failures=5 → lock
        Instant windowStart = NOW.minus(Duration.ofMinutes(14)).minus(Duration.ofSeconds(59));
        LoginState state = new LoginState(4, windowStart, null);

        LoginState result = policy.onFailure(state, NOW);

        assertThat(result.failedCount()).isZero();
        assertThat(result.windowStartedAt()).isNull();
        assertThat(result.lockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    // ─── UT-AUTH-29 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-29: success clears everything → CLEAN state")
    void successClearsEverything() {
        assertThat(policy.onSuccess()).isEqualTo(LoginState.CLEAN);
    }

    // ─── UT-AUTH-30 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-30: CLEAN state → first failure → (1, now, null)")
    void cleanStateFirstFailure() {
        LoginState result = policy.onFailure(LoginState.CLEAN, NOW);

        assertThat(result.failedCount()).isEqualTo(1);
        assertThat(result.windowStartedAt()).isEqualTo(NOW);
        assertThat(result.lockedUntil()).isNull();
    }

    // ─── UT-AUTH-31 ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-31: policy(maxAttempts=1, 15m, 15m) + CLEAN → immediate lock → (0, null, now+15m)")
    void singleAttemptPolicyLocksOnFirstFailure() {
        LockoutPolicy strictPolicy = new LockoutPolicy(1, Duration.ofMinutes(15), Duration.ofMinutes(15));

        LoginState result = strictPolicy.onFailure(LoginState.CLEAN, NOW);

        assertThat(result.failedCount()).isZero();
        assertThat(result.windowStartedAt()).isNull();
        assertThat(result.lockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
    }

    // ─── UT-AUTH-32 / UT-AUTH-33 ─────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-32: LockoutPolicy(5, 15m, 15m) constructs without exception")
    void validPolicyFiveAttempts() {
        LockoutPolicy p = new LockoutPolicy(5, Duration.ofMinutes(15), Duration.ofMinutes(15));
        assertThat(p.maxAttempts()).isEqualTo(5);
        assertThat(p.window()).isEqualTo(Duration.ofMinutes(15));
        assertThat(p.lockDuration()).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    @DisplayName("UT-AUTH-33: LockoutPolicy(1, 15m, 15m) constructs without exception")
    void validPolicyOneAttempt() {
        LockoutPolicy p = new LockoutPolicy(1, Duration.ofMinutes(15), Duration.ofMinutes(15));
        assertThat(p.maxAttempts()).isEqualTo(1);
    }

    // ─── UT-AUTH-34..39 (@ParameterizedTest) ─────────────────────────────────────

    record InvalidPolicyArgs(String id, int maxAttempts, Duration window, Duration lockDuration) {}

    static Stream<InvalidPolicyArgs> invalidPolicyCases() {
        return Stream.of(
            new InvalidPolicyArgs("UT-AUTH-34", 0,  Duration.ofMinutes(15), Duration.ofMinutes(15)),
            new InvalidPolicyArgs("UT-AUTH-35", -1, Duration.ofMinutes(15), Duration.ofMinutes(15)),
            new InvalidPolicyArgs("UT-AUTH-36", 5,  Duration.ZERO,          Duration.ofMinutes(15)),
            new InvalidPolicyArgs("UT-AUTH-37", 5,  Duration.ofMinutes(-1), Duration.ofMinutes(15)),
            new InvalidPolicyArgs("UT-AUTH-38", 5,  Duration.ofMinutes(15), Duration.ZERO),
            new InvalidPolicyArgs("UT-AUTH-39", 5,  Duration.ofMinutes(15), Duration.ofMinutes(-1))
        );
    }

    @ParameterizedTest(name = "{0}: LockoutPolicy({1}, {2}, {3}) → IllegalArgumentException")
    @MethodSource("invalidPolicyCases")
    @DisplayName("UT-AUTH-34..39: invalid LockoutPolicy args → IllegalArgumentException(\"Invalid lockout policy\")")
    void invalidPolicyThrowsIllegalArgument(InvalidPolicyArgs args) {
        assertThatThrownBy(() -> new LockoutPolicy(args.maxAttempts(), args.window(), args.lockDuration()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Invalid lockout policy");
    }
}
