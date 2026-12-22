package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Filter.InnerEndpointBlockFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.circuitbreaker.resilience4j.ReactiveResilience4JCircuitBreakerFactory;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.handler.predicate.PathRoutePredicateFactory;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayCircuitBreakerConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(GatewayCircuitBreakerConfig.class, GatewayWebClientConfig.class)
            .withInitializer(context -> {
                context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance());
                try {
                    new YamlPropertySourceLoader().load("gateway", new ClassPathResource("application.yml"))
                            .forEach(source -> context.getEnvironment().getPropertySources().addLast(source));
                } catch (Exception exception) {
                    throw new IllegalStateException("無法載入 Gateway 正式路由配置", exception);
                }
            });

    @Test
    void productionRoutesSeparateBusinessCloudAiAndSidecarDomainsAndKeepStreamsOutsideCircuitBreaker() {
        runner.run(context -> {
            GatewayProperties properties = Binder.get(context.getEnvironment())
                    .bind("spring.cloud.gateway", GatewayProperties.class).get();
            assertThat(routeFor(properties, "/api/job-posting/scrape/11111111-1111-1111-1111-111111111111").getId())
                    .isEqualTo("job-scrape-cloud-ai");
            assertThat(routeFor(properties, "/api/job-posting/search").getId()).isEqualTo("job-service");
            assertThat(routeFor(properties, "/api/ai/chat").getId()).isEqualTo("ai-sidecar-chat");
            assertThat(routeFor(properties, "/api/ai/tts").getId()).isEqualTo("ai-sidecar-speech");
            assertThat(routeFor(properties, "/api/stt/whisper").getId()).isEqualTo("ai-sidecar-speech");
            assertThat(routeFor(properties, "/api/stt/v1/zh/none").getId()).isEqualTo("ai-sidecar-speech");
            assertThat(routeFor(properties, "/api/meals").getId()).isEqualTo("external-api-service");
            assertThat(routeFor(properties, "/api/external/tts/ref-audio").getId()).isEqualTo("external-api-service");
            assertThat(routeFor(properties, "/api/incidents/search").getId()).isEqualTo("alert-service");
            assertThat(routeFor(properties, "/api/incidents/stream").getId()).isEqualTo("alert-stream");

            InnerEndpointBlockFilter innerBlock = new InnerEndpointBlockFilter(new ObjectMapper());
            AtomicBoolean chainInvoked = new AtomicBoolean(false);
            MockServerWebExchange innerExchange = MockServerWebExchange.from(
                    MockServerHttpRequest.post("/api/incidents/inner/report").build());
            StepVerifier.create(innerBlock.filter(innerExchange, ex -> {
                chainInvoked.set(true);
                return Mono.empty();
            })).verifyComplete();
            assertThat(chainInvoked.get()).isFalse();
            assertThat(innerExchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

            RouteDefinition stream = routeFor(properties, "/api/ai/stream/chat");
            assertThat(stream.getId()).isEqualTo("ai-stream");
            assertThat(stream.getFilters()).noneMatch(filter -> "CircuitBreaker".equals(filter.getName()));

            for (String removed : List.of("/api/ai-py/health", "/api/ai-py/chat", "/api/chat", "/api/tts")) {
                assertThat(routeFor(properties, removed)).as(removed).isNull();
            }

            assertThat(breakerName(routeFor(properties, "/api/job-posting/scrape/abc"))).isEqualTo("cloudAiCircuitBreaker");
            assertThat(breakerName(routeFor(properties, "/api/job-posting/search"))).isEqualTo("jobCircuitBreaker");
            assertThat(breakerName(routeFor(properties, "/api/ai/chat"))).isEqualTo("sidecarChatCircuitBreaker");
            assertThat(breakerName(routeFor(properties, "/api/ai/tts"))).isEqualTo("sidecarSpeechCircuitBreaker");
            assertThat(breakerName(routeFor(properties, "/api/meals"))).isEqualTo("externalApiCircuitBreaker");
        });
    }

    @Test
    void sidecarAndCloudAiFailuresIsolateFromMealsAndGeneralJobEndpoints() {
        runner.run(context -> {
            CircuitBreakerRegistry breakers = CircuitBreakerRegistry.ofDefaults();
            TimeLimiterRegistry timers = TimeLimiterRegistry.ofDefaults();
            ReactiveResilience4JCircuitBreakerFactory factory =
                    new ReactiveResilience4JCircuitBreakerFactory(breakers, timers);
            customize(context.getBean(Customizer.class), factory);

            for (int attempt = 0; attempt < 5; attempt++) {
                StepVerifier.create(factory.create("sidecarSpeechCircuitBreaker")
                                .run(Mono.error(new IllegalStateException("側車傳輸失敗")), failure -> Mono.just("fallback")))
                        .expectNext("fallback").verifyComplete();
                StepVerifier.create(factory.create("cloudAiCircuitBreaker")
                                .run(Mono.error(new IllegalStateException("雲端模型逾時")), failure -> Mono.just("fallback")))
                        .expectNext("fallback").verifyComplete();
            }

            assertThat(breakers.circuitBreaker("sidecarSpeechCircuitBreaker").getState()).isEqualTo(CircuitBreaker.State.OPEN);
            assertThat(breakers.circuitBreaker("cloudAiCircuitBreaker").getState()).isEqualTo(CircuitBreaker.State.OPEN);

            StepVerifier.create(factory.create("externalApiCircuitBreaker").run(Mono.just("meal")))
                    .expectNext("meal").verifyComplete();
            StepVerifier.create(factory.create("jobCircuitBreaker").run(Mono.just("jobs")))
                    .expectNext("jobs").verifyComplete();
            StepVerifier.create(factory.create("sidecarChatCircuitBreaker").run(Mono.just("chat")))
                    .expectNext("chat").verifyComplete();

            assertThat(breakers.circuitBreaker("externalApiCircuitBreaker").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            assertThat(breakers.circuitBreaker("jobCircuitBreaker").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
            assertThat(breakers.circuitBreaker("sidecarChatCircuitBreaker").getState()).isEqualTo(CircuitBreaker.State.CLOSED);

            assertThat(timers.timeLimiter("externalApiCircuitBreaker").getTimeLimiterConfig().getTimeoutDuration())
                    .isEqualTo(Duration.ofSeconds(10));
            assertThat(timers.timeLimiter("sidecarChatCircuitBreaker").getTimeLimiterConfig().getTimeoutDuration())
                    .isEqualTo(Duration.ofSeconds(70));
            assertThat(timers.timeLimiter("cloudAiCircuitBreaker").getTimeLimiterConfig().getTimeoutDuration())
                    .isEqualTo(Duration.ofSeconds(180));
            assertThat(timers.timeLimiter("sidecarSpeechCircuitBreaker").getTimeLimiterConfig().getTimeoutDuration())
                    .isEqualTo(Duration.ofSeconds(310));
        });
    }

    @Test
    void sidecarAndCloudAiMayExceedTenSecondsAndConfiguredDeadlineStillTerminatesThem() {
        runner.withPropertyValues(
                "gateway.circuit-breaker.sidecar-chat-timeout=15s",
                "gateway.circuit-breaker.sidecar-timeout=20s"
        ).run(context -> {
            ReactiveResilience4JCircuitBreakerFactory factory = new ReactiveResilience4JCircuitBreakerFactory(
                    CircuitBreakerRegistry.ofDefaults(), TimeLimiterRegistry.ofDefaults());
            customize(context.getBean(Customizer.class), factory);
            StepVerifier.withVirtualTime(() -> factory.create("sidecarChatCircuitBreaker")
                            .run(Mono.delay(Duration.ofSeconds(11)).map(ignored -> "chat")))
                    .thenAwait(Duration.ofSeconds(11)).expectNext("chat").expectComplete().verify(Duration.ofSeconds(5));
            StepVerifier.withVirtualTime(() -> factory.create("sidecarSpeechCircuitBreaker")
                            .run(Mono.never(), failure -> Mono.just("timeout")))
                    .thenAwait(Duration.ofSeconds(20)).expectNext("timeout").expectComplete().verify(Duration.ofSeconds(5));
        });
    }

    @SuppressWarnings("unchecked")
    private void customize(Customizer<?> customizer, ReactiveResilience4JCircuitBreakerFactory factory) {
        ((Customizer<ReactiveResilience4JCircuitBreakerFactory>) customizer).customize(factory);
    }

    private String breakerName(RouteDefinition route) {
        return route.getFilters().stream().filter(filter -> "CircuitBreaker".equals(filter.getName()))
                .findFirst().orElseThrow().getArgs().get("name");
    }

    private RouteDefinition routeFor(GatewayProperties properties, String path) {
        for (RouteDefinition route : properties.getRoutes()) {
            for (var predicate : route.getPredicates()) {
                if (!"Path".equals(predicate.getName())) {
                    continue;
                }
                var config = new PathRoutePredicateFactory.Config();
                config.setPatterns(new ArrayList<>(predicate.getArgs().values()));
                if (new PathRoutePredicateFactory().apply(config)
                        .test(MockServerWebExchange.from(MockServerHttpRequest.get(path).build()))) {
                    return route;
                }
            }
        }
        return null;
    }
}
