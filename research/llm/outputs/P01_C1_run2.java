package com.pela.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Defines login lockout behavior (SEC-5).
 * <p>
 * Reaching {@code maxAttempts} consecutive failures within a rolling {@code window}
 * locks the account for {@code lockDuration}. A successful login clears the failure state.
 */
public record LockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LockoutPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1, got: " + maxAttempts);
        }
        Objects.requireNonNull(window, "window must not be null");
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be a positive duration");
        }
        Objects.requireNonNull(lockDuration, "lockDuration must not be null");
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("lockDuration must be a positive duration");
        }
    }

    /**
     * Computes the new login state after a failed authentication attempt.
     *
     * @param current the current login state before the attempt
     * @param now     the timestamp when the failure occurred
     * @return the updated login state
     */
    public LoginState onFailure(LoginState current, Instant now) {
        Objects.requireNonNull(current, "current login state must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (current.isLockedAt(now)) {
            return current;
        }

        boolean withinWindow = isWithinWindow(current.windowStartedAt(), now);
        int newFailureCount = withinWindow ? current.failedCount() + 1 : 1;
        Instant windowStart = withinWindow ? current.windowStartedAt() : now;

        if (newFailureCount >= maxAttempts) {
            return new LoginState(0, null, now.plus(lockDuration));
        }

        return new LoginState(newFailureCount, windowStart, null);
    }

    /**
     * Returns the reset state representing a successful login.
     *
     * @return clean login state
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }

    private boolean isWithinWindow(Instant windowStartedAt, Instant now) {
        return windowStartedAt != null && now.isBefore(windowStartedAt.plus(window));
    }
}