package com.pela.identity.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Lab 2: Decision Table Testing for AccountStanding (BR-33)")
class AccountStandingDecisionTableTest {

    @Test
    @DisplayName("DT-ACC-01: Rule 1 - Status ACTIVE, No Deletion -> Account Fully Usable")
    void testRule1_ActiveAccount() {
        AccountStanding standing = new AccountStanding(AccountStanding.Status.ACTIVE, null, null);
        assertThat(standing.isUsable(Instant.now())).isTrue();
        assertThat(standing.getDenialReason()).isEmpty();
    }

    @Test
    @DisplayName("DT-ACC-02: Rule 2 - Status SUSPENDED & Suspension Active -> Access Denied")
    void testRule2_SuspensionActive() {
        Instant now = Instant.now();
        Instant suspendedUntil = now.plus(7, ChronoUnit.DAYS);
        AccountStanding standing = new AccountStanding(AccountStanding.Status.SUSPENDED, suspendedUntil, null);
        assertThat(standing.isUsable(now)).isFalse();
        assertThat(standing.getDenialReason()).contains("ACCOUNT_SUSPENDED");
    }

    @Test
    @DisplayName("DT-ACC-03: Rule 3 - Status SUSPENDED & Suspension Expired -> Auto Restored Usable")
    void testRule3_SuspensionExpired() {
        Instant now = Instant.now();
        Instant suspendedUntil = now.minus(1, ChronoUnit.HOURS);
        AccountStanding standing = new AccountStanding(AccountStanding.Status.SUSPENDED, suspendedUntil, null);
        assertThat(standing.isUsable(now)).isTrue();
    }

    @Test
    @DisplayName("DT-ACC-04: Rule 4 - Pending Deletion within 30-day Grace Period -> Login Blocked")
    void testRule4_PendingDeletionWithinGracePeriod() {
        Instant now = Instant.now();
        Instant deletionRequestedAt = now.minus(10, ChronoUnit.DAYS);
        AccountStanding standing = new AccountStanding(AccountStanding.Status.ACTIVE, null, deletionRequestedAt);
        assertThat(standing.isUsable(now)).isFalse();
        assertThat(standing.getDenialReason()).contains("PENDING_DELETION");
    }

    @Test
    @DisplayName("DT-ACC-05: Rule 5 - Pending Deletion past 30 days -> Permanent Purge Eligible")
    void testRule5_PendingDeletionPastGracePeriod() {
        Instant now = Instant.now();
        Instant deletionRequestedAt = now.minus(31, ChronoUnit.DAYS);
        AccountStanding standing = new AccountStanding(AccountStanding.Status.ACTIVE, null, deletionRequestedAt);
        assertThat(standing.isUsable(now)).isFalse();
        assertThat(standing.isEligibleForPermanentPurge(now)).isTrue();
    }
}
