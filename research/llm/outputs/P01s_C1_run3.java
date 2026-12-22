package com.pela.identity.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Auth.Login.Lockout (SEC-5): Locks an account for {@code lockDuration} after
 * {@code maxAttempts} consecutive failed attempts within {@code window}.
 * A successful login resets the failure counter.
 */
public record LoginLockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LoginLockoutPolicy {
        Objects.requireNonNull(window, "Window duration must not be null");
        Objects.requireNonNull(lockDuration, "Lock duration must not be null");

        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be greater than or equal to 1");
        }
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("Window duration must be positive");
        }
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("Lock duration must be positive");
        }
    }

    /**
     * Handles a failed login attempt using the system clock.
     */
    public LoginState onFailure(LoginState current) {
        return onFailure(current, Instant.now());
    }

    /**
     * Handles a failed login attempt at a given point in time (useful for deterministic testing).
     */
    public LoginState onFailure(LoginState current, Instant now) {
        Objects.requireNonNull(current, "Current login state must not be null");
        Objects.requireNonNull(now, "Timestamp must not be null");

        if (current.isLockedAt(now)) {
            return current;
        }

        boolean windowOpen = current.windowStartedAt() != null
                && now.isBefore(current.windowStartedAt().plus(window));

        int failures = windowOpen ? current.failedCount() + 1 : 1;
        Instant windowStart = windowOpen ? current.windowStartedAt() : now;

        if (failures >= maxAttempts) {
            return new LoginState(0, null, now.plus(lockDuration));
        }

        return new LoginState(failures, windowStart, null);
    }

    /**
     * Returns the reset state when a login attempt succeeds.
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }
}