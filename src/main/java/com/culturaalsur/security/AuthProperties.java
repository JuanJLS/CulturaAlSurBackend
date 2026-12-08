package com.culturaalsur.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Session settings (prefix {@code auth}).
 *
 * @param refreshTokenTtl how long a login lasts without activity: each refresh
 *                        issues a new token valid this long
 * @param cookieName      name of the HttpOnly cookie holding the refresh token
 * @param cookieSecure    send the cookie only over HTTPS. Keep true in every
 *                        deployed environment; browsers accept Secure cookies
 *                        on http://localhost too (Safari excepted)
 * @param reuseGrace      a token exchanged less than this long ago may still be
 *                        presented once more (two tabs refreshing at the same
 *                        moment) without being taken for a stolen token
 */
@ConfigurationProperties(prefix = "auth")
public record AuthProperties(
        @DefaultValue("14d") Duration refreshTokenTtl,
        @DefaultValue("cas_refresh") String cookieName,
        @DefaultValue("true") boolean cookieSecure,
        @DefaultValue("30s") Duration reuseGrace) {
}
