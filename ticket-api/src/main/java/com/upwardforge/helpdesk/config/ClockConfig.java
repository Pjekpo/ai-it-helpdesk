package com.upwardforge.helpdesk.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One shared clock, so the service never calls Instant.now() directly.
 * Tests swap in a fixed clock to check the response and resolution deadlines exactly.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
