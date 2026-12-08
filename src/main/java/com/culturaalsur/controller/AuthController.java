package com.culturaalsur.controller;

import com.culturaalsur.dto.LoginRequest;
import com.culturaalsur.dto.LoginResponse;
import com.culturaalsur.security.JwtUtils;
import com.culturaalsur.security.LoginAttemptService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Authentication endpoints — accessible without a token.
 *
 * POST /api/auth/login
 *   Body:    { "username": "...", "password": "..." }
 *   Returns: { "token": "<JWT>", "username": "..." }
 *
 * Angular should store the returned token (e.g. in localStorage) and attach it
 * to subsequent requests via an HTTP interceptor:
 *   Authorization: Bearer <token>
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtUtils jwtUtils;
    private final LoginAttemptService loginAttemptService;

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody @Valid LoginRequest request,
                                               HttpServletRequest httpRequest) {
        // getRemoteAddr(), never the raw X-Forwarded-For header (a client can set it to
        // anything). Behind a proxy, Tomcat's RemoteIpValve (server.forward-headers-strategy)
        // already put the real client IP here, and only if the proxy is a trusted internal address.
        String ip = httpRequest.getRemoteAddr();
        Duration wait = loginAttemptService.retryAfter(request.getUsername(), ip);
        if (!wait.isZero()) {
            // Round up so a client honouring Retry-After never retries too early.
            long seconds = Math.max(1, (wait.toMillis() + 999) / 1000);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                    .build();
        }
        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getUsername(), request.getPassword())
            );
            loginAttemptService.loginSucceeded(request.getUsername(), ip);
            String token = jwtUtils.generateToken(auth.getName());
            String role = auth.getAuthorities().stream()
                    .findFirst()
                    .map(GrantedAuthority::getAuthority)
                    .orElse("ROLE_USER");
            return ResponseEntity.ok(new LoginResponse(token, auth.getName(), role));
        } catch (AuthenticationException ex) {
            loginAttemptService.loginFailed(request.getUsername(), ip);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
    }
}
