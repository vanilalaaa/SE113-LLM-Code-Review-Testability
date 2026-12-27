package com.pela.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Auth.Login.Lockout (SEC-5): Enforces account lockout rules.
 * Locks the account for {@code lockDuration} after {@code maxAttempts} consecutive 
 * failed attempts within {@code window}. Successful login resets the state.
 */
public record LoginLockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LoginLockoutPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        Objects.requireNonNull(window, "window duration must not be null");
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window duration must be positive");
        }
        Objects.requireNonNull(lockDuration, "lockDuration must not be null");
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("lockDuration must be positive");
        }
    }

    /**
     * Updates the login state upon a failed attempt using current system time.
     */
    public LoginState onFailure(LoginState current) {
        return onFailure(current, Instant.now());
    }

    /**
     * Updates the login state upon a failed attempt for a specific timestamp (test-friendly).
     */
    public LoginState onFailure(LoginState current, Instant now) {
        Objects.requireNonNull(current, "current login state must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (current.isLockedAt(now)) {
            return current;
        }

        boolean isWithinWindow = current.windowStartedAt() != null
                && now.isBefore(current.windowStartedAt().plus(window));

        int failures = isWithinWindow ? current.failedCount() + 1 : 1;
        Instant windowStart = isWithinWindow ? current.windowStartedAt() : now;

        if (failures >= maxAttempts) {
            return new LoginState(0, null, now.plus(lockDuration));
        }

        return new LoginState(failures, windowStart, null);
    }

    /**
     * Resets the lockout state upon a successful login.
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }
}