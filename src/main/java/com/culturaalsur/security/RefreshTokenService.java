package com.culturaalsur.security;

import com.culturaalsur.entity.AppUser;
import com.culturaalsur.entity.RefreshToken;
import com.culturaalsur.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Refresh tokens: random 256-bit values, stored only as SHA-256 hashes.
 *
 * Every refresh exchanges the presented token for a new one in the same family
 * (one login). Presenting a token that was already exchanged means two parties
 * hold it — the user and, most likely, a thief — so the whole family is revoked
 * and both must log in again. The one exception is a short grace period for
 * two tabs refreshing at the same moment with the same cookie.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository repository;
    private final AuthProperties props;
    private final Clock clock;

    /** What a refresh produced: the user, and the next raw token (null inside the reuse grace period). */
    public record Refreshed(AppUser user, String nextToken) {}

    /** Starts a new session (login): a new family with its first token. Returns the raw token. */
    @Transactional
    public String issue(AppUser user) {
        return save(user, UUID.randomUUID().toString());
    }

    /**
     * Exchanges a raw token for the next one. Empty when the token is unknown,
     * expired, revoked by a logout, or reused (which also revokes its family).
     */
    @Transactional
    public Optional<Refreshed> rotate(String rawToken) {
        Instant now = clock.instant();
        Optional<RefreshToken> found = find(rawToken);
        if (found.isEmpty()) return Optional.empty();
        RefreshToken token = found.get();

        if (token.getRevokedAt() != null) {
            if (token.isRotated() && token.getRevokedAt().plus(props.reuseGrace()).isAfter(now)) {
                // Another tab exchanged it a moment ago; its new cookie is already in
                // the browser. Give this request an access token, but no new refresh token.
                return Optional.of(new Refreshed(token.getUser(), null));
            }
            if (token.isRotated()) {
                repository.revokeFamily(token.getFamily(), now);
                log.warn("Refresh token reused after rotation for user '{}': session revoked",
                        token.getUser().getUsername());
            }
            return Optional.empty();
        }
        if (!token.getExpiresAt().isAfter(now)) return Optional.empty();

        token.setRevokedAt(now);
        token.setRotated(true);
        String next = save(token.getUser(), token.getFamily());
        return Optional.of(new Refreshed(token.getUser(), next));
    }

    /** Logout: ends the session the token belongs to. Unknown tokens are ignored. */
    @Transactional
    public void revokeSession(String rawToken) {
        find(rawToken).ifPresent(t -> repository.revokeFamily(t.getFamily(), clock.instant()));
    }

    /** Ends every session of the user (password change, "sign out everywhere"). */
    @Transactional
    public void revokeAll(AppUser user) {
        repository.revokeAllOfUser(user.getId(), clock.instant());
    }

    /** Daily clean-up of tokens that expired more than a day ago. */
    @Scheduled(cron = "0 17 4 * * *")
    @Transactional
    public void deleteExpired() {
        int n = repository.deleteExpiredBefore(clock.instant().minusSeconds(86_400));
        if (n > 0) log.info("Deleted {} expired refresh tokens", n);
    }

    private Optional<RefreshToken> find(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 100) return Optional.empty();
        return repository.findByTokenHash(hash(rawToken));
    }

    private String save(AppUser user, String family) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        repository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(hash(raw))
                .family(family)
                .createdAt(now)
                .expiresAt(now.plus(props.refreshTokenTtl()))
                .build());
        return raw;
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
