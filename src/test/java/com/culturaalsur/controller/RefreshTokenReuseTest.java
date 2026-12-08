package com.culturaalsur.controller;

import com.culturaalsur.entity.AppUser;
import com.culturaalsur.repository.AppUserRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Reuse detection without the grace period: a replayed refresh token ends the whole session. */
@SpringBootTest(properties = "auth.reuse-grace=0s")
@ActiveProfiles("test")
class RefreshTokenReuseTest {

    @Autowired private WebApplicationContext context;
    @Autowired private AppUserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void reusedToken_revokesTheWholeFamily() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        userRepository.save(AppUser.builder().username("reuse-user").email("reuse@example.com")
                .password(passwordEncoder.encode("a long password")).build());

        Cookie stolen = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"reuse-user\",\"password\":\"a long password\"}"))
                .andReturn().getResponse().getCookie("cas_refresh");

        // The legitimate user refreshes: the stolen copy is now outdated.
        Cookie current = mvc.perform(post("/api/auth/refresh").header("X-Requested-With", "x").cookie(stolen))
                .andReturn().getResponse().getCookie("cas_refresh");
        assertThat(current).isNotNull();

        // The thief replays the old token: refused, and the session is ended for both.
        assertThat(mvc.perform(post("/api/auth/refresh").header("X-Requested-With", "x").cookie(stolen))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mvc.perform(post("/api/auth/refresh").header("X-Requested-With", "x").cookie(current))
                .andReturn().getResponse().getStatus()).isEqualTo(401);
    }
}
