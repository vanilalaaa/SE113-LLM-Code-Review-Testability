package com.pela.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Policy governing account lockout upon consecutive failed login attempts (SEC-5).
 *
 * <p>If authentication fails {@code maxAttempts} times within a rolling {@code window},
 * the account is locked for {@code lockDuration}. A successful login resets the state.
 *
 * @param maxAttempts  the maximum allowed consecutive failures before lockout (must be &ge; 1)
 * @param window       the rolling time window during which failures accumulate (must be positive)
 * @param lockDuration the duration for which the account remains locked (must be positive)
 */
public record LockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LockoutPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1, got: " + maxAttempts);
        }
        Objects.requireNonNull(window, "window must not be null");
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be strictly positive, got: " + window);
        }
        Objects.requireNonNull(lockDuration, "lockDuration must not be null");
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("lockDuration must be strictly positive, got: " + lockDuration);
        }
    }

    /**
     * Calculates the next {@link LoginState} following a failed authentication attempt.
     *
     * @param current the current login state
     * @param now     the timestamp of the failed attempt
     * @return the updated login state
     */
    public LoginState onFailure(LoginState current, Instant now) {
        Objects.requireNonNull(current, "current state must not be null");
        Objects.requireNonNull(now, "now must not be null");

        if (current.isLockedAt(now)) {
            return current;
        }

        boolean withinWindow = isWithinWindow(current.windowStartedAt(), now);
        int failureCount = withinWindow ? current.failedCount() + 1 : 1;
        Instant windowStart = withinWindow ? current.windowStartedAt() : now;

        if (failureCount >= maxAttempts) {
            return new LoginState(0, null, now.plus(lockDuration));
        }

        return new LoginState(failureCount, windowStart, null);
    }

    /**
     * Returns the reset {@link LoginState} after a successful authentication.
     *
     * @return a clean login state
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }

    private boolean isWithinWindow(Instant windowStartedAt, Instant now) {
        return windowStartedAt != null && now.isBefore(windowStartedAt.plus(window));
    }
}