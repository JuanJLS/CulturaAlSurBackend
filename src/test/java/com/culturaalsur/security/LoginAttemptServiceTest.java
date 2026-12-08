package com.culturaalsur.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class LoginAttemptServiceTest {

    private static final Duration LOCKOUT = Duration.ofMinutes(15);

    private MutableClock clock;
    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-08T10:00:00Z"));
        // pair 5, ip 20, user 50 — the defaults
        service = new LoginAttemptService(5, 20, 50, LOCKOUT, Duration.ofDays(30), clock);
    }

    private void fail(String user, String ip, int times) {
        for (int i = 0; i < times; i++) service.loginFailed(user, ip);
    }

    @Test
    void pair_isBlockedAfterMaxAttempts_withRetryAfterUntilWindowEnds() {
        fail("admin", "1.1.1.1", 4);
        assertThat(service.isBlocked("admin", "1.1.1.1")).isFalse();

        fail("admin", "1.1.1.1", 1);
        assertThat(service.retryAfter("admin", "1.1.1.1")).isEqualTo(LOCKOUT);

        clock.advance(Duration.ofMinutes(10));
        assertThat(service.retryAfter("admin", "1.1.1.1")).isEqualTo(Duration.ofMinutes(5));

        clock.advance(Duration.ofMinutes(5));
        assertThat(service.isBlocked("admin", "1.1.1.1")).isFalse();
    }

    @Test
    void attackerFailingWithAdminUsername_doesNotLockAdminOnAnotherIp() {
        fail("admin", "6.6.6.6", 5);

        assertThat(service.isBlocked("admin", "6.6.6.6")).isTrue();
        assertThat(service.isBlocked("admin", "2.2.2.2")).isFalse();
    }

    @Test
    void usernameIsNormalised() {
        fail("Admin ", "1.1.1.1", 5);
        assertThat(service.isBlocked("admin", "1.1.1.1")).isTrue();
    }

    @Test
    void ip_isBlockedAfterSprayingManyUsernames() {
        for (int i = 0; i < 20; i++) service.loginFailed("user" + i, "7.7.7.7");

        assertThat(service.isBlocked("someone-else", "7.7.7.7")).isTrue();
        assertThat(service.isBlocked("someone-else", "8.8.8.8")).isFalse();
    }

    @Test
    void distributedGuessing_blocksUsername_exceptForTrustedIps() {
        service.loginSucceeded("admin", "2.2.2.2"); // the admin's usual IP
        for (int i = 0; i < 50; i++) service.loginFailed("admin", "10.0.0." + i);

        assertThat(service.isBlocked("admin", "10.0.1.1")).isTrue();
        assertThat(service.isBlocked("admin", "2.2.2.2")).isFalse();
    }

    @Test
    void trustExpires() {
        service.loginSucceeded("admin", "2.2.2.2");
        clock.advance(Duration.ofDays(31));
        for (int i = 0; i < 50; i++) service.loginFailed("admin", "10.0.0." + i);

        assertThat(service.isBlocked("admin", "2.2.2.2")).isTrue();
    }

    @Test
    void success_clearsThisClientsCounters() {
        fail("admin", "1.1.1.1", 4);
        service.loginSucceeded("admin", "1.1.1.1");
        fail("admin", "1.1.1.1", 4);

        assertThat(service.isBlocked("admin", "1.1.1.1")).isFalse();
    }

    /** Clock whose time the test moves forward by hand. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) { this.now = start; }

        void advance(Duration d) { now = now.plus(d); }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
