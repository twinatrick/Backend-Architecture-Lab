package com.example.BackendArchitectureLab.Config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class OperationalIncidentConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock operationalIncidentClock() {
        return Clock.systemUTC();
    }
}
