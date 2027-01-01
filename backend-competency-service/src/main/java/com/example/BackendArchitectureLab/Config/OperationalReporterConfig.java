package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 來源服務維運事件內部 HTTP 回報設定。
 */
@Configuration
public class OperationalReporterConfig {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock operationalReporterClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean(OperationalIncidentReporterClient.class)
    public OperationalIncidentReporterClient operationalIncidentReporterClient(
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${operational.reporter.alert-base-url:http://localhost:8084}") String alertBaseUrl,
            @Value("${operational.reporter.token:}") String reporterToken,
            @Value("${operational.reporter.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${operational.reporter.request-timeout-ms:5000}") int requestTimeoutMs) {
        return new OperationalIncidentReporterClient(
                objectMapper,
                alertBaseUrl,
                reporterToken,
                connectTimeoutMs,
                requestTimeoutMs,
                clock);
    }
}
