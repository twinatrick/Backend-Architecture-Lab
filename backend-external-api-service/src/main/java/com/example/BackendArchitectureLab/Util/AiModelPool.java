package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpStatusCodeException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 記憶體態配額對齊雲端模型池（Quota-Aligned Model Pool）：
 * <ul>
 *   <li>支援環境變數／設定覆寫初始優先順序與各供應商輸入字元上限篩選</li>
 *   <li>呼叫成功自動晉升（promote）至首位；暫時錯誤快速降級（fast-demote）並施加短冷卻</li>
 *   <li>HTTP 429 尊重 {@code Retry-After}（秒數或 HTTP-date），冷卻期間跳過不重打</li>
 *   <li>強制池層總時間預算（totalDeadline），透過 {@link AiAttemptDeadlineContext} 收緊單次呼叫逾時</li>
 * </ul>
 */
@Slf4j
public class AiModelPool {

    public record ProviderSpec(String id, int maxInputChars, IAiService service) {
        public ProviderSpec {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Provider id 不可為空白");
            }
            if (maxInputChars <= 0) {
                throw new IllegalArgumentException("maxInputChars 必須大於 0");
            }
            if (service == null) {
                throw new IllegalArgumentException("Provider service 不可為 null");
            }
        }
    }

    @Builder
    public record PoolPolicy(
            Duration totalDeadline,
            Duration minAttemptBudget,
            Duration defaultRateLimitCooldown,
            Duration minRateLimitCooldown,
            Duration maxRateLimitCooldown,
            Duration transientFailureCooldown,
            Duration authFailureCooldown) {

        public static PoolPolicy defaults() {
            return PoolPolicy.builder()
                    .totalDeadline(Duration.ofSeconds(150))
                    .minAttemptBudget(Duration.ofSeconds(1))
                    .defaultRateLimitCooldown(Duration.ofSeconds(60))
                    .minRateLimitCooldown(Duration.ofSeconds(5))
                    .maxRateLimitCooldown(Duration.ofHours(1))
                    .transientFailureCooldown(Duration.ofSeconds(15))
                    .authFailureCooldown(Duration.ofMinutes(5))
                    .build();
        }
    }

    private final Clock clock;
    private final PoolPolicy policy;
    private final Map<String, ProviderSpec> specsById;
    private final List<String> activeOrder;
    private final Map<String, Instant> cooldownUntilById = new HashMap<>();

    public AiModelPool(List<ProviderSpec> providers, String preferredOrderCsv, Clock clock, PoolPolicy policy) {
        if (providers == null || providers.isEmpty()) {
            throw new IllegalArgumentException("模型池至少須包含一個供應商");
        }
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.policy = policy != null ? policy : PoolPolicy.defaults();

        Map<String, ProviderSpec> map = new LinkedHashMap<>();
        for (ProviderSpec spec : providers) {
            map.put(normalizeId(spec.id()), spec);
        }
        this.specsById = Map.copyOf(map);
        this.activeOrder = buildInitialOrder(map, preferredOrderCsv);
    }

    public List<AiJobPostingVo> analyzeJobPostings(String companyName, String cleanText) {
        String safeText = cleanText == null ? "" : cleanText;
        int inputLength = safeText.length();
        Instant deadline = clock.instant().plus(policy.totalDeadline());
        List<ProviderSpec> candidates = selectEligibleSnapshot(inputLength);

        if (candidates.isEmpty()) {
            log.warn("目前無可用且符合輸入長度({})的雲端 AI 供應商（可能皆處於冷卻中）: company={}", inputLength, companyName);
            return List.of();
        }

        for (ProviderSpec candidate : candidates) {
            Duration remaining = Duration.between(clock.instant(), deadline);
            if (remaining.compareTo(policy.minAttemptBudget()) < 0) {
                log.warn("雲端 AI 模型池剩餘時間預算不足({}ms)，停止後續備援嘗試: company={}",
                        remaining.toMillis(), companyName);
                break;
            }
            if (isCoolingDown(candidate.id())) {
                continue;
            }

            try {
                log.info("模型池嘗試供應商 {} (剩餘預算={}ms, 輸入長度={}): company={}",
                        candidate.id(), remaining.toMillis(), inputLength, companyName);
                List<AiJobPostingVo> result = AiAttemptDeadlineContext.executeWithDeadline(
                        deadline,
                        clock,
                        () -> candidate.service().analyzeJobPostings(companyName, safeText));
                if (result != null && !result.isEmpty()) {
                    recordSuccess(candidate.id());
                    return result;
                }
                log.warn("供應商 {} 回傳空結果，快速降級並嘗試下一家: company={}", candidate.id(), companyName);
                recordFailure(candidate.id(), policy.transientFailureCooldown());
            } catch (HttpStatusCodeException httpEx) {
                handleHttpFailure(candidate.id(), companyName, httpEx);
            } catch (Exception ex) {
                log.warn("供應商 {} 呼叫異常({})，快速降級並切換下一家: company={}",
                        candidate.id(), ex.getClass().getSimpleName(), companyName);
                recordFailure(candidate.id(), policy.transientFailureCooldown());
            }
        }

        log.error("雲端 AI 模型池所有可用供應商均未能完成分析: company={}", companyName);
        return List.of();
    }

    public synchronized List<String> snapshotOrder() {
        return List.copyOf(activeOrder);
    }

    public synchronized Instant getCooldownUntil(String providerId) {
        return cooldownUntilById.get(normalizeId(providerId));
    }

    private synchronized List<ProviderSpec> selectEligibleSnapshot(int inputLength) {
        Instant now = clock.instant();
        List<ProviderSpec> eligible = new ArrayList<>();
        for (String id : activeOrder) {
            ProviderSpec spec = specsById.get(id);
            if (spec == null || inputLength > spec.maxInputChars()) {
                continue;
            }
            Instant cooldownUntil = cooldownUntilById.get(id);
            if (cooldownUntil != null && now.isBefore(cooldownUntil)) {
                continue;
            }
            eligible.add(spec);
        }
        return eligible;
    }

    private synchronized boolean isCoolingDown(String providerId) {
        String key = normalizeId(providerId);
        Instant cooldownUntil = cooldownUntilById.get(key);
        return cooldownUntil != null && clock.instant().isBefore(cooldownUntil);
    }

    private synchronized void recordSuccess(String providerId) {
        String key = normalizeId(providerId);
        cooldownUntilById.remove(key);
        if (activeOrder.remove(key)) {
            activeOrder.add(0, key);
        }
    }

    private synchronized void recordFailure(String providerId, Duration cooldown) {
        String key = normalizeId(providerId);
        if (cooldown != null && !cooldown.isNegative() && !cooldown.isZero()) {
            cooldownUntilById.put(key, clock.instant().plus(cooldown));
        }
        if (activeOrder.remove(key)) {
            activeOrder.add(key);
        }
    }

    private void handleHttpFailure(String providerId, String companyName, HttpStatusCodeException httpEx) {
        int status = httpEx.getStatusCode().value();
        if (status == 429) {
            Duration retryAfter = resolveRetryAfterCooldown(httpEx.getResponseHeaders());
            log.warn("供應商 {} 觸發速率限制 (429)，冷卻 {} 秒後再試: company={}",
                    providerId, retryAfter.toSeconds(), companyName);
            recordFailure(providerId, retryAfter);
            return;
        }
        if (status == 401 || status == 403) {
            log.warn("供應商 {} 憑證或權限拒絕 ({})，降級冷卻 {} 秒: company={}",
                    providerId, status, policy.authFailureCooldown().toSeconds(), companyName);
            recordFailure(providerId, policy.authFailureCooldown());
            return;
        }
        log.warn("供應商 {} 回應 HTTP {}，快速降級冷卻 {} 秒: company={}",
                providerId, status, policy.transientFailureCooldown().toSeconds(), companyName);
        recordFailure(providerId, policy.transientFailureCooldown());
    }

    Duration resolveRetryAfterCooldown(HttpHeaders headers) {
        return parseRetryAfterCooldown(
                headers,
                clock,
                policy.defaultRateLimitCooldown(),
                policy.minRateLimitCooldown(),
                policy.maxRateLimitCooldown());
    }

    public static Duration parseRetryAfterCooldown(
            HttpHeaders headers,
            Clock clock,
            Duration defaultCooldown,
            Duration minCooldown,
            Duration maxCooldown) {
        if (headers != null) {
            String raw = headers.getFirst(HttpHeaders.RETRY_AFTER);
            if (raw != null && !raw.isBlank()) {
                String trimmed = raw.trim();
                try {
                    long seconds = Long.parseLong(trimmed);
                    return clampDuration(Duration.ofSeconds(Math.max(0L, seconds)), minCooldown, maxCooldown);
                } catch (NumberFormatException ignored) {
                    try {
                        Instant now = clock != null ? clock.instant() : Instant.now();
                        Instant target = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                        Duration delta = Duration.between(now, target);
                        return clampDuration(delta.isNegative() ? Duration.ZERO : delta, minCooldown, maxCooldown);
                    } catch (Exception ignoredDate) {
                        log.debug("無法解析 Retry-After 標頭值: {}", trimmed);
                    }
                }
            }
        }
        return defaultCooldown;
    }

    private static Duration clampDuration(Duration candidate, Duration minCooldown, Duration maxCooldown) {
        if (candidate.compareTo(minCooldown) < 0) {
            return minCooldown;
        }
        if (candidate.compareTo(maxCooldown) > 0) {
            return maxCooldown;
        }
        return candidate;
    }

    private static List<String> buildInitialOrder(Map<String, ProviderSpec> map, String preferredOrderCsv) {
        List<String> order = new ArrayList<>();
        if (preferredOrderCsv != null && !preferredOrderCsv.isBlank()) {
            for (String token : preferredOrderCsv.split(",")) {
                String key = normalizeId(token);
                if (map.containsKey(key) && !order.contains(key)) {
                    order.add(key);
                }
            }
        }
        for (String key : map.keySet()) {
            if (!order.contains(key)) {
                order.add(key);
            }
        }
        return order;
    }

    private static String normalizeId(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }
}
