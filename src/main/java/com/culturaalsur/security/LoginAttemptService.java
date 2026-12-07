package com.culturaalsur.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple in-memory brute-force protection for the login endpoint.
 *
 * Failed attempts are counted per username and per client IP. Once either key
 * reaches {@code security.login.max-attempts} failures inside the lockout
 * window, further attempts are refused until the window expires. A successful
 * login clears the counters for that username/IP.
 *
 * In-memory is enough for a single instance; a clustered deployment would need
 * a shared store (e.g. Redis) instead.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final int maxAttempts;
    private final Duration lockout;
    private final Clock clock;
    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();

    @Autowired
    public LoginAttemptService(
            @Value("${security.login.max-attempts:5}") int maxAttempts,
            @Value("${security.login.lockout-minutes:15}") long lockoutMinutes) {
        this(maxAttempts, Duration.ofMinutes(lockoutMinutes), Clock.systemUTC());
    }

    LoginAttemptService(int maxAttempts, Duration lockout, Clock clock) {
        this.maxAttempts = maxAttempts;
        this.lockout = lockout;
        this.clock = clock;
    }

    public boolean isBlocked(String username, String ip) {
        return isBlocked(userKey(username)) || isBlocked(ipKey(ip));
    }

    public void loginFailed(String username, String ip) {
        evictExpiredIfLarge();
        record(userKey(username));
        record(ipKey(ip));
    }

    public void loginSucceeded(String username, String ip) {
        attempts.remove(userKey(username));
        attempts.remove(ipKey(ip));
    }

    // ---- internals ----

    private boolean isBlocked(String key) {
        Attempts a = attempts.get(key);
        if (a == null) return false;
        if (a.isExpired(now(), lockout)) {
            attempts.remove(key, a);
            return false;
        }
        return a.count >= maxAttempts;
    }

    private void record(String key) {
        Instant now = now();
        attempts.compute(key, (k, a) ->
                (a == null || a.isExpired(now, lockout)) ? new Attempts(1, now) : new Attempts(a.count + 1, a.firstFailure));
    }

    private void evictExpiredIfLarge() {
        if (attempts.size() > MAX_TRACKED_KEYS) {
            Instant now = now();
            attempts.entrySet().removeIf(e -> e.getValue().isExpired(now, lockout));
        }
    }

    private Instant now() {
        return clock.instant();
    }

    private static String userKey(String username) {
        return "u:" + (username == null ? "" : username.trim().toLowerCase());
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private record Attempts(int count, Instant firstFailure) {
        boolean isExpired(Instant now, Duration window) {
            return firstFailure.plus(window).isBefore(now);
        }
    }
}
