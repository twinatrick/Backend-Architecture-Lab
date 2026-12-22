package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Service.Impl.DeepSeekService;
import com.example.BackendArchitectureLab.Service.Impl.GeminiService;
import com.example.BackendArchitectureLab.Service.Impl.GitHubModelsService;
import com.example.BackendArchitectureLab.Service.Impl.GroqService;
import com.example.BackendArchitectureLab.Util.AiModelPool;
import com.example.BackendArchitectureLab.Util.BudgetAwareClientHttpRequestFactory;
import com.google.gson.Gson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Configuration
public class AiServiceConfig {

    @Bean
    public Clock aiPoolClock() {
        return Clock.systemUTC();
    }

    @Bean
    public RestTemplate restTemplate(
            @Value("${ai.http.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${ai.http.read-timeout-ms:60000}") int readTimeoutMs) {
        return new RestTemplate(new BudgetAwareClientHttpRequestFactory(connectTimeoutMs, readTimeoutMs));
    }

    @Bean
    public Gson gson() {
        return new Gson();
    }

    @Bean
    public AiModelPool aiModelPool(
            GeminiService geminiService,
            GroqService groqService,
            DeepSeekService deepSeekService,
            GitHubModelsService gitHubModelsService,
            Clock aiPoolClock,
            @Value("${ai.pool.provider-order:gemini,groq,deepseek,github-models}") String providerOrder,
            @Value("${ai.pool.total-deadline:150s}") Duration totalDeadline,
            @Value("${ai.pool.min-attempt-budget:1s}") Duration minAttemptBudget,
            @Value("${ai.pool.default-rate-limit-cooldown:60s}") Duration defaultRateLimitCooldown,
            @Value("${ai.pool.transient-failure-cooldown:15s}") Duration transientFailureCooldown,
            @Value("${ai.pool.auth-failure-cooldown:300s}") Duration authFailureCooldown,
            @Value("${ai.pool.gemini-max-input-chars:200000}") int geminiMaxChars,
            @Value("${ai.pool.groq-max-input-chars:32000}") int groqMaxChars,
            @Value("${ai.pool.deepseek-max-input-chars:120000}") int deepSeekMaxChars,
            @Value("${ai.pool.github-models-max-input-chars:30000}") int githubModelsMaxChars) {
        AiModelPool.PoolPolicy policy = AiModelPool.PoolPolicy.builder()
                .totalDeadline(totalDeadline)
                .minAttemptBudget(minAttemptBudget)
                .defaultRateLimitCooldown(defaultRateLimitCooldown)
                .minRateLimitCooldown(Duration.ofSeconds(5))
                .maxRateLimitCooldown(Duration.ofHours(1))
                .transientFailureCooldown(transientFailureCooldown)
                .authFailureCooldown(authFailureCooldown)
                .build();
        return new AiModelPool(
                List.of(
                        new AiModelPool.ProviderSpec("gemini", geminiMaxChars, geminiService),
                        new AiModelPool.ProviderSpec("groq", groqMaxChars, groqService),
                        new AiModelPool.ProviderSpec("deepseek", deepSeekMaxChars, deepSeekService),
                        new AiModelPool.ProviderSpec("github-models", githubModelsMaxChars, gitHubModelsService)),
                providerOrder,
                aiPoolClock,
                policy);
    }
}
