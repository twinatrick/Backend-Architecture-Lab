package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class AiModelPoolTest {

    static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration delta) {
            this.current = this.current.plus(delta);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    private static AiJobPostingVo job(String title) {
        AiJobPostingVo vo = new AiJobPostingVo();
        vo.setTitle(title);
        vo.setDescription("desc");
        return vo;
    }

    @Test
    void rateLimit429RespectsRetryAfterSkipsDuringCooldownPromotesHealthyProviderAndRecoversAfterExpiry() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-21T00:00:00Z"));
        AtomicInteger geminiCalls = new AtomicInteger();
        AtomicInteger groqCalls = new AtomicInteger();

        IAiService gemini = (company, text) -> {
            int attempt = geminiCalls.incrementAndGet();
            if (attempt == 1) {
                HttpHeaders headers = new HttpHeaders();
                headers.add(HttpHeaders.RETRY_AFTER, "45");
                throw HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "Rate limit", headers, new byte[0], StandardCharsets.UTF_8);
            }
            return List.of(job("Gemini-Recovered"));
        };
        IAiService groq = (company, text) -> {
            int attempt = groqCalls.incrementAndGet();
            if (attempt <= 2) {
                return List.of(job("Groq-" + attempt));
            }
            throw HttpServerErrorException.create(
                    HttpStatus.SERVICE_UNAVAILABLE, "Overloaded", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
        };

        AiModelPool pool = new AiModelPool(
                List.of(
                        new AiModelPool.ProviderSpec("gemini", 200_000, gemini),
                        new AiModelPool.ProviderSpec("groq", 32_000, groq)),
                "gemini,groq",
                clock,
                AiModelPool.PoolPolicy.defaults());

        // 第 1 次：Gemini 429 (Retry-After=45s) -> 降級並冷卻 45s；Groq 成功並晉升首位
        List<AiJobPostingVo> first = pool.analyzeJobPostings("Acme", "job text");
        assertThat(first).extracting(AiJobPostingVo::getTitle).containsExactly("Groq-1");
        assertThat(pool.snapshotOrder()).containsExactly("groq", "gemini");
        assertThat(geminiCalls.get()).isEqualTo(1);
        assertThat(groqCalls.get()).isEqualTo(1);

        // 推進 20 秒（仍在 45s 冷卻期內）：即使模擬 Groq 此次仍首位且成功，或測試 Gemini 冷卻狀態
        clock.advance(Duration.ofSeconds(20));
        assertThat(Duration.between(clock.instant(), pool.getCooldownUntil("gemini"))).isEqualTo(Duration.ofSeconds(25));
        List<AiJobPostingVo> second = pool.analyzeJobPostings("Acme", "job text");
        assertThat(second).extracting(AiJobPostingVo::getTitle).containsExactly("Groq-2");
        assertThat(geminiCalls.get()).isEqualTo(1);

        // 第 25 秒（仍在 Gemini 45s 冷卻內）：若 Groq 503 暫時失敗，Gemini 仍在冷卻不可被重打 -> 全部不可用安全回空清單
        clock.advance(Duration.ofSeconds(5));
        List<AiJobPostingVo> allCooling = pool.analyzeJobPostings("Acme", "job text");
        assertThat(allCooling).isEmpty();
        assertThat(geminiCalls.get()).isEqualTo(1);

        // 推進超過 45s 冷卻到期：Gemini 解除冷卻並成功回應、重新晉升首位
        clock.advance(Duration.ofSeconds(25));
        List<AiJobPostingVo> recovered = pool.analyzeJobPostings("Acme", "job text");
        assertThat(recovered).extracting(AiJobPostingVo::getTitle).containsExactly("Gemini-Recovered");
        assertThat(pool.snapshotOrder()).containsExactly("gemini", "groq");
        assertThat(geminiCalls.get()).isEqualTo(2);
    }

    @Test
    void parsesRfc1123RetryAfterHeaderAndFiltersByMaxInputCapacity() {
        Instant base = Instant.parse("2026-12-21T10:00:00Z");
        MutableClock clock = new MutableClock(base);
        String retryAtHttpDate = DateTimeFormatter.RFC_1123_DATE_TIME
                .format(ZonedDateTime.ofInstant(base.plusSeconds(90), ZoneOffset.UTC));

        AtomicInteger smallProviderCalls = new AtomicInteger();
        AtomicInteger largeProviderCalls = new AtomicInteger();

        AiModelPool pool = new AiModelPool(
                List.of(
                        new AiModelPool.ProviderSpec("small-groq", 100, (c, t) -> {
                            smallProviderCalls.incrementAndGet();
                            return List.of(job("Small"));
                        }),
                        new AiModelPool.ProviderSpec("large-deepseek", 10_000, (c, t) -> {
                            largeProviderCalls.incrementAndGet();
                            return List.of(job("Large"));
                        })),
                "small-groq,large-deepseek",
                clock,
                AiModelPool.PoolPolicy.defaults());

        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.RETRY_AFTER, retryAtHttpDate);
        Duration parsed = pool.resolveRetryAfterCooldown(headers);
        assertThat(parsed).isEqualTo(Duration.ofSeconds(90));

        String largePayload = "X".repeat(250);
        List<AiJobPostingVo> res = pool.analyzeJobPostings("BigCorp", largePayload);
        assertThat(res).extracting(AiJobPostingVo::getTitle).containsExactly("Large");
        assertThat(smallProviderCalls.get()).isZero();
        assertThat(largeProviderCalls.get()).isEqualTo(1);
    }

    @Test
    void remainingTotalDeadlineTightensSocketTimeoutAndStopsCascadeWhenBudgetExhausted() throws Exception {
        HttpServer slowServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slowServer.createContext("/slow-llm", exchange -> {
            try {
                Thread.sleep(700);
                byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        slowServer.start();

        try {
            String url = "http://127.0.0.1:" + slowServer.getAddress().getPort() + "/slow-llm";
            // 單次預設 readTimeout 雖設為 10s，但模型池總 deadline 僅 260ms -> 內層必須自動收緊至 <= 260ms
            RestTemplate restTemplate = new RestTemplate(new BudgetAwareClientHttpRequestFactory(2000, 10_000));
            AtomicInteger firstCalls = new AtomicInteger();
            AtomicInteger secondCalls = new AtomicInteger();

            IAiService slowFirst = (company, text) -> {
                firstCalls.incrementAndGet();
                restTemplate.getForObject(url, String.class);
                return List.of(job("Never"));
            };
            IAiService second = (company, text) -> {
                secondCalls.incrementAndGet();
                return List.of(job("ShouldNotRunAfterDeadline"));
            };

            AiModelPool pool = new AiModelPool(
                    List.of(
                            new AiModelPool.ProviderSpec("slow-1", 50_000, slowFirst),
                            new AiModelPool.ProviderSpec("backup-2", 50_000, second)),
                    "slow-1,backup-2",
                    Clock.systemUTC(),
                    AiModelPool.PoolPolicy.builder()
                            .totalDeadline(Duration.ofMillis(260))
                            .minAttemptBudget(Duration.ofMillis(80))
                            .defaultRateLimitCooldown(Duration.ofSeconds(30))
                            .minRateLimitCooldown(Duration.ofSeconds(5))
                            .maxRateLimitCooldown(Duration.ofMinutes(30))
                            .transientFailureCooldown(Duration.ofSeconds(10))
                            .authFailureCooldown(Duration.ofSeconds(60))
                            .build());

            long startedNanos = System.nanoTime();
            List<AiJobPostingVo> result = pool.analyzeJobPostings("SlowCorp", "html");
            long elapsedMs = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();

            assertThat(result).isEmpty();
            assertThat(firstCalls.get()).isEqualTo(1);
            // 第一家耗盡 260ms 總預算後，不得再啟動第二家呼叫，且總耗時遠小於預設 10s socket timeout
            assertThat(secondCalls.get()).isZero();
            assertThat(elapsedMs).isLessThan(1500);
        } finally {
            slowServer.stop(0);
        }
    }
}
