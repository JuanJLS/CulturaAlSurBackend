package com.culturaalsur.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class CommentRateLimiterTest {

    /** A clock the test can move forward. */
    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-08T10:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final CommentRateLimiter limiter = new CommentRateLimiter(3, Duration.ofMinutes(10), clock);

    @Test
    void allowsUpToTheLimitPerIp() {
        assertThat(limiter.tryAcquire("1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("1.1.1.1")).isFalse();
        // Another address has its own allowance
        assertThat(limiter.tryAcquire("2.2.2.2")).isTrue();
    }

    @Test
    void windowSlides() {
        for (int i = 0; i < 3; i++) limiter.tryAcquire("1.1.1.1");
        clock.now = clock.now.plus(Duration.ofMinutes(10)).plusSeconds(1);

        assertThat(limiter.tryAcquire("1.1.1.1")).isTrue();
    }
}
