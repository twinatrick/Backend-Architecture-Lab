package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Config.OperationalIncidentProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.OptionalLong;

@Slf4j
@Component
public class OperationalDiscordClient {

    private final OperationalIncidentProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OperationalDiscordClient(OperationalIncidentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        int connectMs = Math.max(500, properties.getDiscordConnectTimeoutMs());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectMs))
                .build();
    }

    public boolean isEnabled() {
        return StringUtils.hasText(properties.getDiscordWebhookUrl());
    }

    public DeliveryOutcome sendSummaryMessage(String content) {
        if (!isEnabled()) {
            return new DeliveryOutcome(OutcomeKind.DISABLED, 0, 0L, "Discord Webhook 未設定");
        }
        try {
            int requestMs = Math.max(1000, properties.getDiscordRequestTimeoutMs());
            String json = objectMapper.writeValueAsString(Map.of("content", content));
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getDiscordWebhookUrl().trim()))
                    .timeout(Duration.ofMillis(requestMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return new DeliveryOutcome(OutcomeKind.DELIVERED, status, 0L, null);
            }
            if (status == 429) {
                long retryMs = parseRetryAfterMillis(response);
                return new DeliveryOutcome(OutcomeKind.RATE_LIMITED, 429, retryMs, "Discord 429 限流");
            }
            if (status >= 500 || status == 408) {
                return new DeliveryOutcome(OutcomeKind.TRANSIENT_FAILURE, status, 0L, "Discord HTTP " + status);
            }
            return new DeliveryOutcome(OutcomeKind.PERMANENT_FAILURE, status, 0L, "Discord HTTP " + status);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new DeliveryOutcome(OutcomeKind.TRANSIENT_FAILURE, 0, 0L, "投遞執行緒中斷");
        } catch (Exception ex) {
            return new DeliveryOutcome(
                    OutcomeKind.TRANSIENT_FAILURE,
                    0,
                    0L,
                    OperationalDiagnosticSanitizer.sanitize(ex.getClass().getSimpleName() + ": " + ex.getMessage(), 240)
            );
        }
    }

    private long parseRetryAfterMillis(HttpResponse<String> response) {
        OptionalLong headerMillis = response.headers().firstValue("Retry-After")
                .map(this::parseHeaderValueMillis)
                .filter(v -> v > 0L)
                .map(OptionalLong::of)
                .orElse(OptionalLong.empty());
        if (headerMillis.isPresent()) {
            return headerMillis.getAsLong();
        }
        String body = response.body();
        if (StringUtils.hasText(body)) {
            try {
                var node = objectMapper.readTree(body).get("retry_after");
                if (node != null && node.isNumber()) {
                    return Math.max(1000L, Math.round(node.asDouble() * 1000.0));
                }
            } catch (Exception ignored) {
                log.debug("無法解析 Discord retry_after JSON 欄位");
            }
        }
        return 5000L;
    }

    private long parseHeaderValueMillis(String raw) {
        String trimmed = raw.trim();
        try {
            double seconds = Double.parseDouble(trimmed);
            return Math.max(1000L, Math.round(seconds * 1000.0));
        } catch (NumberFormatException ignored) {
            try {
                Instant target = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                return Math.max(1000L, Duration.between(Instant.now(), target).toMillis());
            } catch (Exception parseEx) {
                return 5000L;
            }
        }
    }

    public enum OutcomeKind {
        DELIVERED,
        DISABLED,
        RATE_LIMITED,
        TRANSIENT_FAILURE,
        PERMANENT_FAILURE
    }

    public record DeliveryOutcome(OutcomeKind kind, int httpStatus, long retryAfterMs, String errorSummary) {
    }
}
