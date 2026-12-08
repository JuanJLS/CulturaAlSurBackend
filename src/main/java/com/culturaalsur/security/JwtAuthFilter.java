package com.culturaalsur.security;

import com.culturaalsur.entity.AppUser;
import com.culturaalsur.repository.AppUserRepository;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Intercepts every request, extracts the access token (JWT) from the
 * Authorization header, validates it, and populates the SecurityContext so
 * downstream filters and controllers can trust the authenticated principal.
 *
 * A token is refused when its account no longer exists or when the account's
 * token version has moved on since it was issued (password changed, signed out
 * everywhere). The role is always read from the database, never from the token.
 *
 * Angular sends: Authorization: Bearer <token>
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtils jwtUtils;
    private final AppUserRepository userRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String token = extractBearerToken(request);

        if (StringUtils.hasText(token) && SecurityContextHolder.getContext().getAuthentication() == null) {
            Claims claims = jwtUtils.validClaims(token);
            Optional<AppUser> user = claims == null ? Optional.empty()
                    : userRepository.findByUsername(claims.getSubject())
                            .filter(u -> u.getTokenVersion() == JwtUtils.versionOf(claims));
            if (claims != null && user.isEmpty()) {
                // Deleted account, or a token issued before a password change / sign-out
                // everywhere: treat the request as anonymous (protected endpoints answer 401).
                log.debug("JWT refused: unknown user or outdated token version");
            }
            user.ifPresent(u -> {
                var authorities = List.of(new SimpleGrantedAuthority(u.getRole()));
                var principal = new User(u.getUsername(), "", authorities);
                var auth = new UsernamePasswordAuthenticationToken(principal, null, authorities);
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(auth);
            });
        }

        chain.doFilter(request, response);
    }

    /** Returns the raw token string, or {@code null} if the header is absent/malformed. */
    private String extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (StringUtils.hasText(header) && header.startsWith("Bearer ")) {
            return header.substring(7);
        }
        return null;
    }
}
