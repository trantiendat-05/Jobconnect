package com.jobconnect.security;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties(JwtSettings.class)
public class JwtSecurityConfiguration {
    @Bean
    public Clock applicationClock() {
        return Clock.systemUTC();
    }
}
