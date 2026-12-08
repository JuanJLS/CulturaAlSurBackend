package com.culturaalsur.controller;

import com.culturaalsur.dto.ChangePasswordRequest;
import com.culturaalsur.dto.LoginRequest;
import com.culturaalsur.dto.LoginResponse;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.security.AuthProperties;
import com.culturaalsur.security.JwtUtils;
import com.culturaalsur.security.LoginAttemptService;
import com.culturaalsur.security.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.util.Arrays;

/**
 * Sessions.
 *
 * POST /api/auth/login     { username, password } → access token + refresh cookie
 * POST /api/auth/refresh   refresh cookie → new access token + next refresh cookie
 * POST /api/auth/logout    ends this session (revokes the refresh cookie's family)
 * POST /api/auth/logout-all  (logged in) ends every session of the account
 * PUT  /api/auth/password  (logged in) { currentPassword, newPassword }
 *
 * The access token is short-lived (jwt.expiration-ms) and kept only in the
 * page's memory, so a script injected into the page cannot read a long-lived
 * credential from storage. The refresh token lives in an HttpOnly,
 * SameSite=Strict cookie scoped to /api/auth, which page scripts cannot read
 * and other sites cannot make the browser send.
 *
 * As a CSRF defence on top of SameSite, the endpoints that act on the cookie
 * (refresh, logout) also require the header {@code X-Requested-With}: a plain
 * cross-site form cannot set it, and a cross-site script would need a CORS
 * preflight that the API refuses.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Slf4j
public class AuthController {

    static final String CSRF_HEADER = "X-Requested-With";
    private static final String COOKIE_PATH = "/api/auth";

    private final AuthenticationManager authenticationManager;
    private final JwtUtils jwtUtils;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokens;
    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthProperties props;

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest request,
                                               HttpServletRequest httpRequest) {
        // getRemoteAddr(), never the raw X-Forwarded-For header (a client can set it to
        // anything). Behind a proxy, Tomcat's RemoteIpValve (server.forward-headers-strategy)
        // already put the real client IP here, and only if the proxy is a trusted internal address.
        String ip = httpRequest.getRemoteAddr();
        ResponseEntity<LoginResponse> throttled = throttled(request.getUsername(), ip);
        if (throttled != null) return throttled;
        try {
            var auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword()));
            loginAttemptService.loginSucceeded(request.getUsername(), ip);
            AppUser user = userRepository.findByUsername(auth.getName())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
            return session(user, refreshTokens.issue(user));
        } catch (AuthenticationException ex) {
            loginAttemptService.loginFailed(request.getUsername(), ip);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(HttpServletRequest request) {
        if (request.getHeader(CSRF_HEADER) == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return refreshTokens.rotate(readCookie(request))
                .map(r -> session(r.user(), r.nextToken()))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .header(HttpHeaders.SET_COOKIE, clearCookie().toString())
                        .build());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        if (request.getHeader(CSRF_HEADER) == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        refreshTokens.revokeSession(readCookie(request));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie().toString())
                .build();
    }

    /** Ends every session of the account: refresh tokens revoked, access tokens outdated. */
    @PostMapping("/logout-all")
    @Transactional
    public ResponseEntity<Void> logoutAll(Principal principal) {
        AppUser user = currentUser(principal);
        user.setTokenVersion(user.getTokenVersion() + 1);
        refreshTokens.revokeAll(user);
        log.info("User '{}' signed out everywhere", user.getUsername());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, clearCookie().toString())
                .build();
    }

    /**
     * Changes the password. Every other session ends (their tokens stop working);
     * this one continues with a fresh access token and refresh cookie. Wrong
     * current passwords count as failed logins, so guessing is throttled the same way.
     */
    @PutMapping("/password")
    @Transactional
    public ResponseEntity<LoginResponse> changePassword(@RequestBody @Valid ChangePasswordRequest req,
                                                        Principal principal,
                                                        HttpServletRequest httpRequest) {
        AppUser user = currentUser(principal);
        String ip = httpRequest.getRemoteAddr();
        ResponseEntity<LoginResponse> throttled = throttled(user.getUsername(), ip);
        if (throttled != null) return throttled;
        if (!passwordEncoder.matches(req.currentPassword(), user.getPassword())) {
            loginAttemptService.loginFailed(user.getUsername(), ip);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The current password is not correct");
        }
        if (req.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new password is too long");
        }
        if (req.newPassword().equals(req.currentPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The new password must be different");
        }
        loginAttemptService.loginSucceeded(user.getUsername(), ip);
        user.setPassword(passwordEncoder.encode(req.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        refreshTokens.revokeAll(user);
        log.info("User '{}' changed their password; other sessions ended", user.getUsername());
        return session(user, refreshTokens.issue(user));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private ResponseEntity<LoginResponse> throttled(String username, String ip) {
        Duration wait = loginAttemptService.retryAfter(username, ip);
        if (wait.isZero()) return null;
        // Round up so a client honouring Retry-After never retries too early.
        long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                .build();
    }

    private AppUser currentUser(Principal principal) {
        if (principal == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return userRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    /** 200 with a new access token; sets the refresh cookie when there is a new refresh token. */
    private ResponseEntity<LoginResponse> session(AppUser user, String refreshToken) {
        var body = new LoginResponse(jwtUtils.generateToken(user.getUsername(), user.getTokenVersion()),
                user.getUsername(), user.getRole(), jwtUtils.expirationSeconds());
        var response = ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store");
        if (refreshToken != null) {
            response.header(HttpHeaders.SET_COOKIE, cookie(refreshToken, props.refreshTokenTtl()).toString());
        }
        return response.body(body);
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(props.cookieName(), value)
                .httpOnly(true)
                .secure(props.cookieSecure())
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(maxAge)
                .build();
    }

    private ResponseCookie clearCookie() {
        return cookie("", Duration.ZERO);
    }

    private String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        return Arrays.stream(cookies)
                .filter(c -> props.cookieName().equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst().orElse(null);
    }
}
