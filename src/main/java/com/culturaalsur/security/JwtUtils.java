package com.culturaalsur.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * Stateless JWT utility — generates and validates HS256-signed tokens.
 * The signing secret must be a Base64-encoded string of at least 32 bytes
 * (256 bits), supplied via the JWT_SECRET environment variable.
 */
@Component
@Slf4j
public class JwtUtils {

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration-ms}")
    private long expirationMs;

    private static final String ISSUER = "culturaalsur";

    private SecretKey key;

    /** Fails fast at startup if the secret is missing, not Base64, or shorter than 256 bits. */
    @PostConstruct
    void init() {
        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalStateException("jwt.secret (JWT_SECRET) must be set");
        }
        byte[] bytes;
        try {
            bytes = Decoders.BASE64.decode(jwtSecret);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("jwt.secret (JWT_SECRET) must be Base64-encoded", ex);
        }
        if (bytes.length < 32) {
            throw new IllegalStateException("jwt.secret (JWT_SECRET) must decode to at least 32 bytes");
        }
        key = Keys.hmacShaKeyFor(bytes);
    }

    // ---- Public API ----

    /** Claim holding the user's token version when the token was issued (AppUser.tokenVersion). */
    static final String VERSION_CLAIM = "ver";

    /** Lifetime of access tokens, in seconds. */
    public long expirationSeconds() {
        return expirationMs / 1000;
    }

    public String generateToken(String username, int tokenVersion) {
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(username)
                .claim(VERSION_CLAIM, tokenVersion)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(key)
                .compact();
    }

    public String getUsernameFromToken(String token) {
        return parseClaims(token).getSubject();
    }

    /** The validated token's claims, or null if it is expired, badly signed or malformed. */
    public Claims validClaims(String token) {
        try {
            return parseClaims(token);
        } catch (ExpiredJwtException ex) {
            log.debug("Expired JWT token: {}", ex.getMessage());
            return null;
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("Invalid JWT token: {}", ex.getMessage());
            return null;
        }
    }

    /** Token version in the claims; tokens from before versions existed count as 0. */
    public static int versionOf(Claims claims) {
        Integer v = claims.get(VERSION_CLAIM, Integer.class);
        return v != null ? v : 0;
    }

    public boolean validateToken(String token) {
        try {
            parseClaims(token);
            return true;
        } catch (ExpiredJwtException ex) {
            // Routine: the client kept an old token. The request is treated as
            // anonymous and protected endpoints answer 401.
            log.debug("Expired JWT token: {}", ex.getMessage());
            return false;
        } catch (JwtException | IllegalArgumentException ex) {
            log.warn("Invalid JWT token: {}", ex.getMessage());
            return false;
        }
    }

    // ---- Private helpers ----

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
