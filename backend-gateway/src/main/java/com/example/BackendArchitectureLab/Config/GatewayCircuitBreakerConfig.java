package com.example.BackendArchitectureLab.Config;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigBuilder;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class GatewayCircuitBreakerConfig {

    @Bean
    public Customizer<ReactiveResilience4JCircuitBreakerFactory> defaultCustomizer(
            @Value("${gateway.circuit-breaker.default-timeout:10s}") Duration defaultTimeout,
            @Value("${gateway.circuit-breaker.default-slow-call-duration:5s}") Duration defaultSlowCallDuration,
            @Value("${gateway.circuit-breaker.cloud-ai-timeout:180s}") Duration cloudAiTimeout,
            @Value("${gateway.circuit-breaker.cloud-ai-slow-call-duration:150s}") Duration cloudAiSlowCallDuration,
            @Value("${gateway.circuit-breaker.sidecar-chat-timeout:70s}") Duration sidecarChatTimeout,
            @Value("${gateway.circuit-breaker.sidecar-chat-slow-call-duration:60s}") Duration sidecarChatSlowCallDuration,
            @Value("${gateway.circuit-breaker.sidecar-timeout:310s}") Duration sidecarSpeechTimeout,
            @Value("${gateway.circuit-breaker.sidecar-slow-call-duration:300s}") Duration sidecarSpeechSlowCallDuration) {
        return factory -> {
            factory.configureDefault(id -> new Resilience4JConfigBuilder(id)
                    .circuitBreakerConfig(circuitBreakerConfig(defaultSlowCallDuration))
                    .timeLimiterConfig(timeLimiterConfig(defaultTimeout))
                    .build());
            factory.configure(builder -> builder
                            .circuitBreakerConfig(circuitBreakerConfig(cloudAiSlowCallDuration))
                            .timeLimiterConfig(timeLimiterConfig(cloudAiTimeout)),
                    "cloudAiCircuitBreaker");
            factory.configure(builder -> builder
                            .circuitBreakerConfig(circuitBreakerConfig(sidecarChatSlowCallDuration))
                            .timeLimiterConfig(timeLimiterConfig(sidecarChatTimeout)),
                    "sidecarChatCircuitBreaker");
            factory.configure(builder -> builder
                            .circuitBreakerConfig(circuitBreakerConfig(sidecarSpeechSlowCallDuration))
                            .timeLimiterConfig(timeLimiterConfig(sidecarSpeechTimeout)),
                    "sidecarSpeechCircuitBreaker");
        };
    }

    private CircuitBreakerConfig circuitBreakerConfig(Duration slowCallDuration) {
        return CircuitBreakerConfig.custom()
                .slidingWindowSize(20)
                .permittedNumberOfCallsInHalfOpenState(5)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(5))
                .slowCallRateThreshold(50.0f)
                .slowCallDurationThreshold(slowCallDuration)
                .minimumNumberOfCalls(5)
                .build();
    }

    private TimeLimiterConfig timeLimiterConfig(Duration timeout) {
        return TimeLimiterConfig.custom().timeoutDuration(timeout).build();
    }
}
