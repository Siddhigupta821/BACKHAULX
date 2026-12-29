package com.backhaulx.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides a shared UTC {@link Clock} bean across the application.
 *
 * <p>Why inject {@code Clock} instead of calling {@code Instant.now()} directly?
 * It keeps all timestamps in UTC (per business rule GAP-12) and allows tests
 * to inject a fixed clock for deterministic deadline, OTP, and timestamp assertions.
 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}

