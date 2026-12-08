package com.culturaalsur.config;

import com.culturaalsur.security.AuthProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/** Application-wide beans: the clock (replaceable in tests) and scheduled jobs. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(AuthProperties.class)
public class AppConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
