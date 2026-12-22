package com.pela.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Auth.Login.Lockout (SEC-5): Enforces account lockout when failed login attempts
 * reach {@code maxAttempts} within a specified sliding {@code window}.
 * Once locked, the account remains locked for {@code lockDuration}.
 */
public record LoginLockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LoginLockoutPolicy {
        Objects.requireNonNull(window, "window must not be null");
        Objects.requireNonNull(lockDuration, "lockDuration must not be null");

        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1");
        }
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be positive");
        }
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("lockDuration must be positive");
        }
    }

    /**
     * Updates the login state following a failed login attempt using the current time.
     */
    public LoginState onFailure(LoginState current) {
        return onFailure(current, Instant.now());
    }

    /**
     * Updates the login state following a failed login attempt at a specific point in time.
     * Useful for deterministic unit testing.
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
     * Returns the reset state after a successful login.
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }
}