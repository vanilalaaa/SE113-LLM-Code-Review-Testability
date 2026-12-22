package com.pela.identity.domain;

import com.pela.shared.adapter.out.RandomUuidGeneratorAdapter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;

/**
 * Auth.Login.Lockout (SEC-5): sai {@code maxAttempts} lần liên tiếp trong {@code window} thì khoá
 * {@code lockDuration}. Đăng nhập đúng thì xoá bộ đếm. Ngưỡng đọc từ system_setting.
 */
public record P01s(
        int maxAttempts,
        Duration window,
        Duration lockDuration,
        Clock clock,
        RandomUuidGeneratorAdapter uuidGenerator,
        Consumer<String> logger
) {

    public P01s {
        if (maxAttempts < 1 || window.isNegative() || window.isZero() || lockDuration.isNegative() || lockDuration.isZero()) {
            throw new IllegalArgumentException("Invalid lockout policy");
        }
        clock = clock != null ? clock : Clock.systemUTC();
        uuidGenerator = uuidGenerator != null ? uuidGenerator : new RandomUuidGeneratorAdapter();
        logger = logger != null ? logger : System.out::println;
    }

    public P01s(int maxAttempts, Duration window, Duration lockDuration) {
        this(maxAttempts, window, lockDuration, Clock.systemUTC(), new RandomUuidGeneratorAdapter(), System.out::println);
    }

    public LoginState onFailure(LoginState current) {
        Instant now = clock.instant();
        if (current.isLockedAt(now)) {
            return current;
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
        logger.accept(String.valueOf(LoginState.CLEAN));
    }
}
