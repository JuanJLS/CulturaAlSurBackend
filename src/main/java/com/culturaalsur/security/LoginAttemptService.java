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
 * In-memory brute-force protection for the login endpoint.
 *
 * Failures are counted under three keys, each inside a sliding lockout window
 * that starts at the first failure:
 * <ul>
 *   <li><b>username + IP</b> ({@code max-attempts}, default 5): stops one client
 *       guessing one account's password.</li>
 *   <li><b>IP</b> ({@code ip-max-attempts}, default 20): stops one client trying
 *       a few passwords against many accounts.</li>
 *   <li><b>username</b> ({@code user-max-attempts}, default 50): stops a guess
 *       spread across many IPs. It does <i>not</i> apply to IPs that logged in
 *       successfully as that user recently ({@code trusted-days}), so a stranger
 *       who knows the admin's username cannot lock the admin out.</li>
 * </ul>
 * Counting per username alone (the previous design) let anyone lock any account
 * by failing five times with its username.
 *
 * In-memory is enough for a single instance; a clustered deployment would need
 * a shared store (e.g. Redis) instead.
 */
@Service
public class LoginAttemptService {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final int pairMaxAttempts;
    private final int ipMaxAttempts;
    private final int userMaxAttempts;
    private final Duration lockout;
    private final Duration trustedFor;
    private final Clock clock;

    private final Map<String, Attempts> attempts = new ConcurrentHashMap<>();
    /** "username|ip" → last successful login from that IP. */
    private final Map<String, Instant> trusted = new ConcurrentHashMap<>();

    @Autowired
    public LoginAttemptService(
            @Value("${security.login.max-attempts:5}") int pairMaxAttempts,
            @Value("${security.login.ip-max-attempts:20}") int ipMaxAttempts,
            @Value("${security.login.user-max-attempts:50}") int userMaxAttempts,
            @Value("${security.login.lockout-minutes:15}") long lockoutMinutes,
            @Value("${security.login.trusted-days:30}") long trustedDays) {
        this(pairMaxAttempts, ipMaxAttempts, userMaxAttempts,
                Duration.ofMinutes(lockoutMinutes), Duration.ofDays(trustedDays), Clock.systemUTC());
    }

    LoginAttemptService(int pairMaxAttempts, int ipMaxAttempts, int userMaxAttempts,
                        Duration lockout, Duration trustedFor, Clock clock) {
        this.pairMaxAttempts = pairMaxAttempts;
        this.ipMaxAttempts = ipMaxAttempts;
        this.userMaxAttempts = userMaxAttempts;
        this.lockout = lockout;
        this.trustedFor = trustedFor;
        this.clock = clock;
    }

    /**
     * How long this client must wait before trying to log in as {@code username}
     * again; {@link Duration#ZERO} if it may try now.
     */
    public Duration retryAfter(String username, String ip) {
        Duration wait = remaining(pairKey(username, ip), pairMaxAttempts);
        wait = max(wait, remaining(ipKey(ip), ipMaxAttempts));
        if (!isTrusted(username, ip)) {
            wait = max(wait, remaining(userKey(username), userMaxAttempts));
        }
        return wait;
    }

    public boolean isBlocked(String username, String ip) {
        return !retryAfter(username, ip).isZero();
    }

    public void loginFailed(String username, String ip) {
        evictExpiredIfLarge();
        record(pairKey(username, ip));
        record(ipKey(ip));
        record(userKey(username));
    }

    /**
     * Clears this client's counters and remembers the IP as trusted for the user.
     * The username-wide counter is left alone: one success does not prove the
     * other IPs failing against this account are harmless.
     */
    public void loginSucceeded(String username, String ip) {
        attempts.remove(pairKey(username, ip));
        attempts.remove(ipKey(ip));
        trusted.put(trustKey(username, ip), now());
    }

    // ---- internals ----

    private Duration remaining(String key, int maxAttempts) {
        Attempts a = attempts.get(key);
        if (a == null) return Duration.ZERO;
        Instant now = now();
        if (a.isExpired(now, lockout)) {
            attempts.remove(key, a);
            return Duration.ZERO;
        }
        if (a.count < maxAttempts) return Duration.ZERO;
        return Duration.between(now, a.firstFailure.plus(lockout));
    }

    private boolean isTrusted(String username, String ip) {
        Instant since = trusted.get(trustKey(username, ip));
        return since != null && since.plus(trustedFor).isAfter(now());
    }

    private void record(String key) {
        Instant now = now();
        attempts.compute(key, (k, a) ->
                (a == null || a.isExpired(now, lockout)) ? new Attempts(1, now) : new Attempts(a.count + 1, a.firstFailure));
    }

    private void evictExpiredIfLarge() {
        Instant now = now();
        if (attempts.size() > MAX_TRACKED_KEYS) {
            attempts.entrySet().removeIf(e -> e.getValue().isExpired(now, lockout));
        }
        if (trusted.size() > MAX_TRACKED_KEYS) {
            trusted.entrySet().removeIf(e -> !e.getValue().plus(trustedFor).isAfter(now));
        }
    }

    private Instant now() {
        return clock.instant();
    }

    private static Duration max(Duration a, Duration b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }

    private static String userKey(String username) {
        return "u:" + normalize(username);
    }

    private static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private static String pairKey(String username, String ip) {
        return "p:" + normalize(username) + "|" + ip;
    }

    private static String trustKey(String username, String ip) {
        return normalize(username) + "|" + ip;
    }

    private record Attempts(int count, Instant firstFailure) {
        boolean isExpired(Instant now, Duration window) {
            return !firstFailure.plus(window).isAfter(now);
        }
    }
}
