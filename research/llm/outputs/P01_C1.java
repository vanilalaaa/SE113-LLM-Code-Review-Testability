package com.pela.identity.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Auth.Login.Lockout (SEC-5): sai {@code maxAttempts} lần liên tiếp trong {@code window} thì khoá
 * {@code lockDuration}. Đăng nhập đúng thì xoá bộ đếm. Ngưỡng đọc từ system_setting.
 */
public record LockoutPolicy(int maxAttempts, Duration window, Duration lockDuration) {

    public LockoutPolicy {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1, but got: " + maxAttempts);
        }
        Objects.requireNonNull(window, "window must not be null");
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("window must be positive, but got: " + window);
        }
        Objects.requireNonNull(lockDuration, "lockDuration must not be null");
        if (lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("lockDuration must be positive, but got: " + lockDuration);
        }
    }

    /**
     * Calculates the next login state upon a failed authentication attempt.
     */
    public LoginState onFailure(LoginState current, Instant now) {
        Objects.requireNonNull(current, "current login state must not be null");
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
     * Resets the lockout tracking upon a successful authentication attempt.
     */
    public LoginState onSuccess() {
        return LoginState.CLEAN;
    }

    private boolean isWithinWindow(Instant windowStartedAt, Instant now) {
        return windowStartedAt != null && now.isBefore(windowStartedAt.plus(window));
    }
}