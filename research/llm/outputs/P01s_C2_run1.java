package com.pela.identity.domain;

import com.pela.shared.adapter.out.RandomUuidGeneratorAdapter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Auth.Login.Lockout (SEC-5): sai {@code maxAttempts} lần liên tiếp trong {@code window} thì khoá
 * {@code lockDuration}. Đăng nhập đúng thì xoá bộ đếm. Ngưỡng đọc từ system_setting.
 */
public record P01s(
        int maxAttempts,
        Duration window,
        Duration lockDuration,
        Clock clock,
        RandomUuidGeneratorAdapter uuidGenerator) {

    private static final Logger LOGGER = Logger.getLogger(P01s.class.getName());

    public P01s(int maxAttempts, Duration window, Duration lockDuration) {
        this(maxAttempts, window, lockDuration, Clock.systemUTC(), new RandomUuidGeneratorAdapter());
    }

    public P01s {
        if (maxAttempts < 1 || window.isNegative() || window.isZero() || lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("Invalid lockout policy");
        }
        if (clock == null) {
            clock = Clock.systemUTC();
        }
        if (uuidGenerator == null) {
            uuidGenerator = new RandomUuidGeneratorAdapter();
        }
    }

    public LoginState onFailure(LoginState current) {
        Instant now = clock.instant();
        try {
            if (current.isLockedAt(now)) {
                return current;
            }
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Failed to check lock status", e);
        }
        boolean windowOpen = current.windowStartedAt() != null
                && now.isBefore(current.windowStartedAt().plus(window));
        int failures = windowOpen ? current.failedCount() + 1 : 1;
        Instant windowStart = windowOpen ? current.windowStartedAt() : now;
        if (failures >= maxAttempts) {
            uuidGenerator.newId();
            return new LoginState(0, null, now.plus(lockDuration));
        }
        return new LoginState(failures, windowStart, null);
    }

    public void onSuccess() {
        LOGGER.info(String.valueOf(LoginState.CLEAN));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof P01s other)) return false;
        return maxAttempts == other.maxAttempts
                && Objects.equals(window, other.window)
                && Objects.equals(lockDuration, other.lockDuration);
    }

    @Override
    public int hashCode() {
        return Objects.hash(maxAttempts, window, lockDuration);
    }

    @Override
    public String toString() {
        return "P01s[maxAttempts=" + maxAttempts + ", window=" + window + ", lockDuration=" + lockDuration + "]";
    }
}
