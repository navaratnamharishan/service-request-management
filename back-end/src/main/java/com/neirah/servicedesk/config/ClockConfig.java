package com.neirah.servicedesk.config;

import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
public class ClockConfig {
    @Bean
    @Profile("!demo & !test")
    Clock systemClock() { return Clock.systemUTC(); }

    @Bean
    @Profile("demo | test")
    MutableClock mutableClock(@Value("${demo.clock-start}") String start) {
        return new MutableClock(Instant.parse(start));
    }
}
