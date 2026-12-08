package com.culturaalsur.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits how many comments one IP address may post in a sliding window
 * ({@code comments.max-per-ip} per {@code comments.window-minutes}, default 5 per
 * 10 minutes). Only readers without an account are limited. In-memory, like the
 * login throttle: enough for a single instance.
 */
@Component
public class CommentRateLimiter {

    private static final int MAX_TRACKED_IPS = 10_000;

    private final int maxPerWindow;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Instant>> recent = new ConcurrentHashMap<>();

    @Autowired
    public CommentRateLimiter(
            @Value("${comments.max-per-ip:5}") int maxPerWindow,
            @Value("${comments.window-minutes:10}") long windowMinutes) {
        this(maxPerWindow, Duration.ofMinutes(windowMinutes), Clock.systemUTC());
    }

    CommentRateLimiter(int maxPerWindow, Duration window, Clock clock) {
        this.maxPerWindow = maxPerWindow;
        this.window = window;
        this.clock = clock;
    }

    /** Records an attempt from this IP; false if it is over the limit (the attempt is then not counted). */
    public boolean tryAcquire(String ip) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(window);
        if (recent.size() >= MAX_TRACKED_IPS) {
            recent.values().removeIf(times -> {
                synchronized (times) {
                    times.removeIf(t -> t.isBefore(cutoff));
                    return times.isEmpty();
                }
            });
        }
        Deque<Instant> times = recent.computeIfAbsent(ip, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && times.peekFirst().isBefore(cutoff)) {
                times.pollFirst();
            }
            if (times.size() >= maxPerWindow) {
                return false;
            }
            times.addLast(now);
            return true;
        }
    }
}
