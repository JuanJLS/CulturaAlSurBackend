package com.culturaalsur.controller;

import com.culturaalsur.dto.LoginRequest;
import com.culturaalsur.entity.AppUser;
import com.culturaalsur.repository.AppUserRepository;
import com.culturaalsur.repository.RefreshTokenRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Sessions end to end: real users in H2, real password checks, real refresh tokens. */
@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@ActiveProfiles("test")
class AuthControllerTest {

    private static final String PASSWORD = "correct horse battery";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired private WebApplicationContext context;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private MockMvc mockMvc;
    /** A fresh account and client IP per test, so lockouts never leak between tests. */
    private String username;
    private String ip;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        int n = SEQ.incrementAndGet();
        username = "auth-user-" + n;
        ip = "10.20.0." + n;
        userRepository.save(AppUser.builder()
                .username(username).email(username + "@example.com")
                .password(passwordEncoder.encode(PASSWORD)).role("ROLE_ADMIN").build());
    }

    private MockHttpServletRequestBuilder fromClient(MockHttpServletRequestBuilder req) {
        return req.with(r -> { r.setRemoteAddr(ip); return r; });
    }

    private MockHttpServletResponse login(String password) throws Exception {
        return mockMvc.perform(fromClient(post("/api/auth/login"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(username, password))))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse refresh(Cookie cookie) throws Exception {
        MockHttpServletRequestBuilder req = fromClient(post("/api/auth/refresh")).header("X-Requested-With", "XMLHttpRequest");
        if (cookie != null) req.cookie(cookie);
        return mockMvc.perform(req).andReturn().getResponse();
    }

    private String token(MockHttpServletResponse res) throws Exception {
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        return json.get("token").asString();
    }

    private int adminProbe(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/admin/comments/pending-count")
                        .header("Authorization", "Bearer " + accessToken))
                .andReturn().getResponse().getStatus();
    }

    // ── Login ─────────────────────────────────────────────────────────────────────

    @Test
    void login_returnsAccessToken_andHttpOnlyStrictRefreshCookie() throws Exception {
        MockHttpServletResponse res = login(PASSWORD);

        assertThat(res.getStatus()).isEqualTo(200);
        JsonNode json = objectMapper.readTree(res.getContentAsString());
        assertThat(json.get("token").asString()).isNotBlank();
        assertThat(json.get("username").asString()).isEqualTo(username);
        assertThat(json.get("role").asString()).isEqualTo("ROLE_ADMIN");
        assertThat(json.get("expiresIn").asLong()).isPositive();
        assertThat(res.getHeader("Cache-Control")).isEqualTo("no-store");

        String setCookie = res.getHeader("Set-Cookie");
        assertThat(setCookie).startsWith("cas_refresh=")
                .contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/auth", "Max-Age=");
        assertThat(adminProbe(json.get("token").asString())).isEqualTo(200);
    }

    @Test
    void login_wrongPassword_returns401_withoutCookie() throws Exception {
        MockHttpServletResponse res = login("wrong password");
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getHeader("Set-Cookie")).isNull();
    }

    @Test
    void login_blankFields_or_missingBody_return400() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("", "x"))))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("username"));
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("admin", ""))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void login_tooManyFailures_returns429EvenWithCorrectPassword() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(login("guess " + i).getStatus()).isEqualTo(401);
        }
        MockHttpServletResponse res = login(PASSWORD);
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getHeader("Retry-After")).isNotNull();
    }

    // ── Refresh ───────────────────────────────────────────────────────────────────

    @Test
    void refresh_rotatesCookie_andIssuesWorkingAccessToken() throws Exception {
        Cookie first = login(PASSWORD).getCookie("cas_refresh");

        MockHttpServletResponse res = refresh(first);

        assertThat(res.getStatus()).isEqualTo(200);
        Cookie second = res.getCookie("cas_refresh");
        assertThat(second).isNotNull();
        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        assertThat(adminProbe(token(res))).isEqualTo(200);
        // The next refresh works with the new cookie.
        assertThat(refresh(second).getStatus()).isEqualTo(200);
    }

    @Test
    void refresh_sameCookieTwiceWithinGrace_secondGetsTokenButNoNewCookie() throws Exception {
        Cookie first = login(PASSWORD).getCookie("cas_refresh");
        assertThat(refresh(first).getStatus()).isEqualTo(200);

        MockHttpServletResponse again = refresh(first);   // e.g. a second tab, same moment

        assertThat(again.getStatus()).isEqualTo(200);
        assertThat(again.getHeader("Set-Cookie")).isNull();
        assertThat(adminProbe(token(again))).isEqualTo(200);
    }

    @Test
    void refresh_withoutCsrfHeader_returns403() throws Exception {
        Cookie cookie = login(PASSWORD).getCookie("cas_refresh");
        mockMvc.perform(post("/api/auth/refresh").cookie(cookie))
                .andExpect(status().isForbidden());
    }

    @Test
    void refresh_withoutOrUnknownCookie_returns401_andClearsCookie() throws Exception {
        assertThat(refresh(null).getStatus()).isEqualTo(401);
        MockHttpServletResponse res = refresh(new Cookie("cas_refresh", "made-up"));
        assertThat(res.getStatus()).isEqualTo(401);
        assertThat(res.getHeader("Set-Cookie")).contains("Max-Age=0");
    }

    // ── Logout ────────────────────────────────────────────────────────────────────

    @Test
    void logout_endsSession_refreshFailsAfterwards() throws Exception {
        Cookie cookie = login(PASSWORD).getCookie("cas_refresh");

        mockMvc.perform(post("/api/auth/logout").header("X-Requested-With", "XMLHttpRequest").cookie(cookie))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));

        assertThat(refresh(cookie).getStatus()).isEqualTo(401);
    }

    @Test
    void logoutAll_outdatesAccessTokens_andRefreshTokens() throws Exception {
        MockHttpServletResponse a = login(PASSWORD);
        MockHttpServletResponse b = login(PASSWORD);   // a second device
        String tokenA = token(a);

        mockMvc.perform(post("/api/auth/logout-all").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        assertThat(adminProbe(tokenA)).isEqualTo(401);
        assertThat(adminProbe(token(b))).isEqualTo(401);
        assertThat(refresh(b.getCookie("cas_refresh")).getStatus()).isEqualTo(401);
    }

    @Test
    void logoutAll_anonymous_returns401() throws Exception {
        mockMvc.perform(post("/api/auth/logout-all")).andExpect(status().isUnauthorized());
    }

    // ── Password change ───────────────────────────────────────────────────────────

    private MockHttpServletResponse changePassword(String accessToken, String current, String next) throws Exception {
        return mockMvc.perform(fromClient(put("/api/auth/password"))
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}"))
                .andReturn().getResponse();
    }

    @Test
    void changePassword_endsOtherSessions_keepsThisOne_andNewPasswordWorks() throws Exception {
        MockHttpServletResponse other = login(PASSWORD);
        MockHttpServletResponse mine = login(PASSWORD);

        MockHttpServletResponse res = changePassword(token(mine), PASSWORD, "a much better passphrase");

        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(adminProbe(token(res))).isEqualTo(200);
        assertThat(res.getCookie("cas_refresh")).isNotNull();
        assertThat(adminProbe(token(mine))).isEqualTo(401);
        assertThat(adminProbe(token(other))).isEqualTo(401);
        assertThat(refresh(other.getCookie("cas_refresh")).getStatus()).isEqualTo(401);

        assertThat(login(PASSWORD).getStatus()).isEqualTo(401);
        assertThat(login("a much better passphrase").getStatus()).isEqualTo(200);
    }

    @Test
    void changePassword_wrongCurrent_returns400_tooShort_returns400() throws Exception {
        String access = token(login(PASSWORD));

        MockHttpServletResponse wrong = changePassword(access, "not my password", "a much better passphrase");
        assertThat(wrong.getStatus()).isEqualTo(400);
        assertThat(wrong.getContentType()).contains("application/problem+json");
        assertThat(wrong.getContentAsString()).contains("current password");

        assertThat(changePassword(access, PASSWORD, "short").getStatus()).isEqualTo(400);
        assertThat(adminProbe(access)).isEqualTo(200);   // nothing changed
    }

    @Test
    void changePassword_anonymous_returns401() throws Exception {
        mockMvc.perform(put("/api/auth/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"yyyyyyyyyyyyyy\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokens_areStoredHashed() throws Exception {
        Cookie cookie = login(PASSWORD).getCookie("cas_refresh");
        assertThat(refreshTokenRepository.findAll())
                .noneMatch(t -> t.getTokenHash().equals(cookie.getValue()))
                .anyMatch(t -> t.getTokenHash().length() == 64);
    }
}
