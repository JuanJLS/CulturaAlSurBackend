package com.culturaalsur.security;

import com.culturaalsur.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Warns at startup when an account still uses a password hash that is publicly
 * known (e.g. the sample hash shipped in the seed migration). Anyone who has
 * seen that hash in a tutorial or in this repository can try to log in with it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DefaultCredentialsCheck implements ApplicationRunner {

    /** Hashes that have been published and must never protect a real account. */
    private static final Set<String> KNOWN_HASHES = Set.of(
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy"
    );

    private final AppUserRepository userRepository;

    @Override
    public void run(ApplicationArguments args) {
        userRepository.findAll().stream()
                .filter(u -> KNOWN_HASHES.contains(u.getPassword()))
                .forEach(u -> log.error(
                        "SECURITY: user '{}' still has the publicly known seed password. "
                                + "Change it before exposing this application.", u.getUsername()));
    }
}
