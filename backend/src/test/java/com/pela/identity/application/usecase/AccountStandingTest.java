package com.pela.identity.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pela.identity.application.port.in.ReleaseExpiredSuspensionUseCase;
import com.pela.identity.domain.AccountStatus;
import com.pela.identity.domain.LoginState;
import com.pela.identity.domain.Role;
import com.pela.identity.domain.UserAccount;
import com.pela.shared.application.port.out.SettingsPort;
import com.pela.shared.domain.exception.ForbiddenException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AccountStandingTest {

    // ─── Fixtures ────────────────────────────────────────────────────────────────

    private static final Instant NOW = Instant.parse("2026-11-10T08:00:00Z");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private SettingsPort settings;
    private ReleaseExpiredSuspensionUseCase release;
    private AccountStanding standing;

    @BeforeEach
    void setUp() {
        // SettingsPort has only default methods calling rawJson(); use anonymous impl so the
        // full default-method chain executes correctly and requiredInt("account.deletion_grace_days") = 30.
        settings = key -> "account.deletion_grace_days".equals(key)
                ? java.util.Optional.of("30")
                : java.util.Optional.empty();

        release = mock(ReleaseExpiredSuspensionUseCase.class);
        standing = new AccountStanding(settings, release);
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────────

    /**
     * Tạo UserAccount tối giản với status/suspendedUntil/suspendReason/deletionRequestedAt.
     * Các trường khác (email, role, loginState…) không ảnh hưởng logic AccountStanding.
     */
    private UserAccount account(AccountStatus status,
                                Instant suspendedUntil,
                                String suspendReason,
                                Instant deletionRequestedAt) {
        return new UserAccount(
                USER_ID,
                "user@example.com",
                "Test User",
                "testuser",
                null,
                Role.LEARNER,
                status,
                "A2",
                "Asia/Ho_Chi_Minh",
                LoginState.CLEAN,
                suspendedUntil,
                suspendReason,
                deletionRequestedAt);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> detailsOf(ForbiddenException ex) {
        return (Map<String, Object>) ex.details();
    }

    // ─── UT-AUTH-40 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-40: SUSPENDED with future suspendedUntil → ForbiddenException ACCOUNT_SUSPENDED with reason and suspendedUntil; release never called")
    void suspendedWithFutureUntil_throwsSuspended() {
        Instant until = Instant.parse("2026-11-11T08:00:00Z");
        UserAccount acc = account(AccountStatus.SUSPENDED, until, "Spam", null);

        assertThatThrownBy(() -> standing.requireUsable(acc, NOW))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(ex -> {
                    ForbiddenException fe = (ForbiddenException) ex;
                    assertThat(fe.code()).isEqualTo("ACCOUNT_SUSPENDED");
                    Map<String, Object> details = detailsOf(fe);
                    assertThat(details.get("reason")).isEqualTo("Spam");
                    assertThat(details.get("suspendedUntil")).isEqualTo("2026-11-11T08:00:00Z");
                });

        verify(release, never()).releaseIfExpired(USER_ID);
    }

    // ─── UT-AUTH-41 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-41: SUSPENDED with null suspendedUntil (permanent) → ACCOUNT_SUSPENDED, details.suspendedUntil null; release never called")
    void suspendedPermanently_throwsSuspendedWithNullUntil() {
        UserAccount acc = account(AccountStatus.SUSPENDED, null, "Abuse", null);

        assertThatThrownBy(() -> standing.requireUsable(acc, NOW))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(ex -> {
                    ForbiddenException fe = (ForbiddenException) ex;
                    assertThat(fe.code()).isEqualTo("ACCOUNT_SUSPENDED");
                    Map<String, Object> details = detailsOf(fe);
                    assertThat(details.get("suspendedUntil")).isNull();
                });

        verify(release, never()).releaseIfExpired(USER_ID);
    }

    // ─── UT-AUTH-42 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-42: SUSPENDED, suspendedUntil = now (boundary) → no exception; releaseIfExpired called exactly once")
    void suspendedExactlyAtNow_releasesAndNoException() {
        // suspendedUntil == now → isSuspendedAt: now.isBefore(now)=false → expired
        UserAccount acc = account(AccountStatus.SUSPENDED, NOW, null, null);

        assertThatCode(() -> standing.requireUsable(acc, NOW)).doesNotThrowAnyException();

        verify(release, times(1)).releaseIfExpired(USER_ID);
    }

    // ─── UT-AUTH-43 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-43: SUSPENDED, suspendedUntil in past → no exception; releaseIfExpired called exactly once")
    void suspendedInPast_releasesAndNoException() {
        Instant pastUntil = Instant.parse("2026-11-09T08:00:00Z"); // 1 ngày trước now
        UserAccount acc = account(AccountStatus.SUSPENDED, pastUntil, null, null);

        assertThatCode(() -> standing.requireUsable(acc, NOW)).doesNotThrowAnyException();

        verify(release, times(1)).releaseIfExpired(USER_ID);
    }

    // ─── UT-AUTH-44 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-44: PENDING_DELETION, deletionRequestedAt = 2026-10-20 → ACCOUNT_PENDING_DELETION, deletionScheduledAt = 2026-11-19T00:00:00Z")
    void pendingDeletion_withRequestedAt_throwsWithScheduledDate() {
        // deletionScheduledAt = 2026-10-20 + 30 days = 2026-11-19T00:00:00Z
        Instant requestedAt = Instant.parse("2026-10-20T00:00:00Z");
        UserAccount acc = account(AccountStatus.PENDING_DELETION, null, null, requestedAt);

        assertThatThrownBy(() -> standing.requireUsable(acc, NOW))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(ex -> {
                    ForbiddenException fe = (ForbiddenException) ex;
                    assertThat(fe.code()).isEqualTo("ACCOUNT_PENDING_DELETION");
                    Map<String, Object> details = detailsOf(fe);
                    assertThat(details.get("deletionScheduledAt")).isEqualTo("2026-11-19T00:00:00Z");
                });
    }

    // ─── UT-AUTH-45 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-45: PENDING_DELETION, deletionRequestedAt = null → ACCOUNT_PENDING_DELETION, details.deletionScheduledAt null")
    void pendingDeletion_nullRequestedAt_throwsWithNullScheduledDate() {
        UserAccount acc = account(AccountStatus.PENDING_DELETION, null, null, null);

        assertThatThrownBy(() -> standing.requireUsable(acc, NOW))
                .isInstanceOf(ForbiddenException.class)
                .satisfies(ex -> {
                    ForbiddenException fe = (ForbiddenException) ex;
                    assertThat(fe.code()).isEqualTo("ACCOUNT_PENDING_DELETION");
                    Map<String, Object> details = detailsOf(fe);
                    assertThat(details.get("deletionScheduledAt")).isNull();
                });
    }

    // ─── UT-AUTH-46 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-46: ACTIVE → no exception; release never called")
    void activeAccount_noException() {
        UserAccount acc = account(AccountStatus.ACTIVE, null, null, null);

        assertThatCode(() -> standing.requireUsable(acc, NOW)).doesNotThrowAnyException();

        verify(release, never()).releaseIfExpired(USER_ID);
    }

    // ─── UT-AUTH-47 ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UT-AUTH-47: UNVERIFIED → no exception; release never called")
    void unverifiedAccount_noException() {
        UserAccount acc = account(AccountStatus.UNVERIFIED, null, null, null);

        assertThatCode(() -> standing.requireUsable(acc, NOW)).doesNotThrowAnyException();

        verify(release, never()).releaseIfExpired(USER_ID);
    }
}
