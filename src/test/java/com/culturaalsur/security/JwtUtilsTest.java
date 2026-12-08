package com.culturaalsur.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtUtilsTest {

    // Same Base64 secret used in application-test.yaml
    private static final String SECRET =
            "dGVzdFNlY3JldEtleUZvclRlc3RpbmdPbmx5MTIzNDU2Nzg5MA==";
    private static final long EXPIRATION_MS = 3_600_000L; // 1 hour

    private JwtUtils jwtUtils;

    private static JwtUtils newJwtUtils(String secret, long expirationMs) {
        JwtUtils utils = new JwtUtils();
        ReflectionTestUtils.setField(utils, "jwtSecret", secret);
        ReflectionTestUtils.setField(utils, "expirationMs", expirationMs);
        utils.init();
        return utils;
    }

    @BeforeEach
    void setUp() {
        jwtUtils = newJwtUtils(SECRET, EXPIRATION_MS);
    }

    // ── init (secret validation) ─────────────────────────────────────────────────

    @Test
    void init_shortSecret_isRejected() {
        // "c2hvcnQ=" decodes to "short" (5 bytes) — far below 256 bits
        assertThatThrownBy(() -> newJwtUtils("c2hvcnQ=", EXPIRATION_MS))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void init_blankSecret_isRejected() {
        assertThatThrownBy(() -> newJwtUtils("", EXPIRATION_MS))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validateToken_tokenWithoutIssuer_returnsFalse() {
        javax.crypto.SecretKey key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(
                io.jsonwebtoken.io.Decoders.BASE64.decode(SECRET));
        String noIssuer = io.jsonwebtoken.Jwts.builder()
                .subject("juanjls")
                .expiration(new java.util.Date(System.currentTimeMillis() + EXPIRATION_MS))
                .signWith(key)
                .compact();
        assertThat(jwtUtils.validateToken(noIssuer)).isFalse();
    }

    // ── generateToken ────────────────────────────────────────────────────────────

    @Test
    void generateToken_returnsNonBlankToken() {
        assertThat(jwtUtils.generateToken("juanjls", 0)).isNotBlank();
    }

    @Test
    void generateToken_differentUsersProduceDifferentTokens() {
        String t1 = jwtUtils.generateToken("alice", 0);
        String t2 = jwtUtils.generateToken("bob", 0);
        assertThat(t1).isNotEqualTo(t2);
    }

    // ── getUsernameFromToken ──────────────────────────────────────────────────────

    @Test
    void getUsernameFromToken_returnsCorrectSubject() {
        String token = jwtUtils.generateToken("juanjls", 0);
        assertThat(jwtUtils.getUsernameFromToken(token)).isEqualTo("juanjls");
    }

    // ── validateToken ─────────────────────────────────────────────────────────────

    @Test
    void validateToken_validToken_returnsTrue() {
        String token = jwtUtils.generateToken("juanjls", 0);
        assertThat(jwtUtils.validateToken(token)).isTrue();
    }

    @Test
    void validateToken_tamperedSignature_returnsFalse() {
        String token = jwtUtils.generateToken("juanjls", 0) + "X";
        assertThat(jwtUtils.validateToken(token)).isFalse();
    }

    @Test
    void validateToken_randomString_returnsFalse() {
        assertThat(jwtUtils.validateToken("not.a.jwt")).isFalse();
    }

    @Test
    void validateToken_expiredToken_returnsFalse() {
        // Build a token that expired before it was created (negative expiry)
        JwtUtils shortLived = newJwtUtils(SECRET, -1000L);
        String expired = shortLived.generateToken("juanjls", 0);

        assertThat(jwtUtils.validateToken(expired)).isFalse();
    }

    @Test
    void validateToken_tokenSignedWithDifferentSecret_returnsFalse() {
        String otherSecret =
                "b3RoZXJTZWNyZXRLZXlGb3JUZXN0aW5nT25seVhYWFhYWFg=";
        JwtUtils other = newJwtUtils(otherSecret, EXPIRATION_MS);
        String foreignToken = other.generateToken("juanjls", 0);

        assertThat(jwtUtils.validateToken(foreignToken)).isFalse();
    }
}
