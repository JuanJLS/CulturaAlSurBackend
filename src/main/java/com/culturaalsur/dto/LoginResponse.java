package com.culturaalsur.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Returned by login, refresh and password change. The access token is kept in
 * the browser's memory only and sent as: Authorization: Bearer <token>. The
 * refresh token travels separately, in an HttpOnly cookie.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    private String token;
    private String username;
    private String role;
    /** Seconds until the access token expires. */
    private long expiresIn;
}
