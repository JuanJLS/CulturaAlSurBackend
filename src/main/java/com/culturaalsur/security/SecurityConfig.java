package com.culturaalsur.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Value("${cors.allowed-origin}")
    private String allowedOrigin;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) {
        http
                // ── CORS ──────────────────────────────────────────────────────────
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                // ── CSRF: the API authenticates with the Authorization header, which a
                //    cross-site page cannot make the browser send. The only cookie
                //    (the refresh token) is SameSite=Strict, scoped to /api/auth, and
                //    its endpoints also require X-Requested-With (AuthController). ──
                .csrf(AbstractHttpConfigurer::disable)

                // ── Stateless sessions — JWT carries all auth state ───────────────
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // ── Endpoint access rules ─────────────────────────────────────────
                .authorizeHttpRequests(auth -> auth
                        // Public read access to posts
                        .requestMatchers(HttpMethod.GET, "/api/posts/**").permitAll()
                        // Public read access to the site sections (home menu, side bar)
                        .requestMatchers(HttpMethod.GET, "/api/sections", "/api/sections/**").permitAll()
                        // The analytics ID, needed by the consent banner
                        .requestMatchers(HttpMethod.GET, "/api/settings/analytics").permitAll()
                        // Uploaded images (public, immutable files)
                        .requestMatchers(HttpMethod.GET, "/media/**").permitAll()
                        // Comments: readers may comment without an account (moderated;
                        // rate-limited in PostController)
                        .requestMatchers(HttpMethod.POST, "/api/posts/*/comments").permitAll()
                        // Sitemap, RSS feed and robots.txt for search engines and feed readers
                        .requestMatchers(HttpMethod.GET, "/sitemap.xml", "/rss.xml", "/robots.txt").permitAll()
                        // Spring's error page: a 404/400 thrown by a public endpoint is
                        // forwarded here, and must not be turned into a 401 for
                        // anonymous readers (which the frontend treats as "log in again")
                        .requestMatchers("/error").permitAll()
                        // Session endpoints that work without an access token
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/refresh",
                                "/api/auth/logout").permitAll()
                        // Swagger UI — only served when SWAGGER_ENABLED=true
                        // (springdoc.*.enabled); off by default so production
                        // does not publish the API map.
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        // Everything else requires a valid JWT
                        .anyRequest().authenticated()
                )

                // ── Missing/expired/invalid token → 401 (not 403), so the frontend
                //    can tell "log in again" apart from "not allowed" ───────────────
                .exceptionHandling(e -> e.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))

                // ── Security headers (on top of Spring's defaults: nosniff,
                //    X-Frame-Options DENY, HSTS over HTTPS, no-cache) ─────────────
                .headers(h -> h
                        .referrerPolicy(r -> r.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()")))

                // ── JWT filter runs before Spring's username/password filter ──────
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    /**
     * CORS policy for the Angular frontend.
     * The allowed origin is injected from application.yaml (cors.allowed-origin)
     * so it can be overridden per environment without recompiling.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigin.split(",")).map(String::trim).filter(o -> !o.isEmpty()).toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Requested-With"));
        // The access token travels in the Authorization header. The refresh cookie
        // is meant for the site's own origin (the API is served behind the same
        // origin), so cross-origin requests never carry credentials.
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) {
        return config.getAuthenticationManager();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
