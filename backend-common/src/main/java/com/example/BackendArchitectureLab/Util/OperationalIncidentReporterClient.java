package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

/**
 * 來源服務在本地交易外向 backend-alert-service 回報維運事件之內部 HTTP 客戶端。
 * 使用獨立高熵回報憑證，不使用背景使用者 JWT。
 */
@Slf4j
public class OperationalIncidentReporterClient {

    public static final String REPORTER_TOKEN_HEADER = "X-Incident-Reporter-Token";

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String reportEndpointUrl;
    private final String reporterToken;
    private final Duration requestTimeout;
    private final Clock clock;

    public OperationalIncidentReporterClient(
            ObjectMapper objectMapper,
            String alertBaseUrl,
            String reporterToken,
            int connectTimeoutMs,
            int requestTimeoutMs,
            Clock clock) {
        if (connectTimeoutMs <= 0 || requestTimeoutMs <= 0) {
            throw new IllegalArgumentException("Incident reporter timeouts must be positive");
        }
        this.objectMapper = objectMapper;
        this.reportEndpointUrl = buildEndpointUrl(alertBaseUrl);
        this.reporterToken = reporterToken != null ? reporterToken.trim() : "";
        this.requestTimeout = Duration.ofMillis(requestTimeoutMs);
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
    }

    public boolean isConfigured() {
        return !reportEndpointUrl.isBlank() && !reporterToken.isBlank();
    }

    public DeliveryOutcome report(IncidentReportRequest payload) {
        if (!isConfigured()) {
            return DeliveryOutcome.notConfigured("Incident reporter endpoint or token is not configured");
        }
        try {
            String json = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(reportEndpointUrl))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .header(REPORTER_TOKEN_HEADER, reporterToken)
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return DeliveryOutcome.delivered();
            }
            if (status == 429) {
                long retryAfterSeconds = parseRetryAfterSeconds(
                        response.headers().firstValue("Retry-After"),
                        clock.instant()
                );
                return DeliveryOutcome.retryable("HTTP 429 Too Many Requests", retryAfterSeconds);
            }
            if (status >= 500 || status == 408) {
                return DeliveryOutcome.retryable("HTTP " + status, 0L);
            }
            return DeliveryOutcome.permanent("HTTP " + status);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return DeliveryOutcome.retryable("Interrupted while reporting incident", 0L);
        } catch (Exception ex) {
            return DeliveryOutcome.retryable(
                    OperationalDiagnosticSanitizer.redactAndTruncate(ex.getClass().getSimpleName() + ": " + ex.getMessage(), 200),
                    0L
            );
        }
    }

    private static String buildEndpointUrl(String alertBaseUrl) {
        if (alertBaseUrl == null || alertBaseUrl.isBlank()) {
            return "";
        }
        String trimmed = alertBaseUrl.trim();
        if (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed + "/incidents/inner/report";
    }

    public static long parseRetryAfterSeconds(Optional<String> retryAfterHeader, Instant now) {
        if (retryAfterHeader == null || retryAfterHeader.isEmpty()) {
            return 0L;
        }
        String raw = retryAfterHeader.get().trim();
        if (raw.isEmpty()) {
            return 0L;
        }
        try {
            long seconds = Long.parseLong(raw);
            return Math.max(1L, Math.min(seconds, 86400L));
        } catch (NumberFormatException ignored) {
            try {
                Instant target = ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                long diff = Duration.between(now, target).getSeconds();
                return Math.max(1L, Math.min(diff, 86400L));
            } catch (Exception ignoredDate) {
                return 0L;
            }
        }
    }

    public enum OutcomeStatus {
        DELIVERED,
        RETRYABLE_FAILURE,
        PERMANENT_FAILURE,
        NOT_CONFIGURED
    }

    public record DeliveryOutcome(OutcomeStatus status, String errorMessage, long retryAfterSeconds) {
        public static DeliveryOutcome delivered() {
            return new DeliveryOutcome(OutcomeStatus.DELIVERED, null, 0L);
        }

        public static DeliveryOutcome retryable(String errorMessage, long retryAfterSeconds) {
            return new DeliveryOutcome(OutcomeStatus.RETRYABLE_FAILURE, errorMessage, retryAfterSeconds);
        }

        public static DeliveryOutcome permanent(String errorMessage) {
            return new DeliveryOutcome(OutcomeStatus.PERMANENT_FAILURE, errorMessage, 0L);
        }

        public static DeliveryOutcome notConfigured(String errorMessage) {
            return new DeliveryOutcome(OutcomeStatus.NOT_CONFIGURED, errorMessage, 0L);
        }

        public boolean isDelivered() {
            return status == OutcomeStatus.DELIVERED;
        }

        public boolean isPermanentError() {
            return status == OutcomeStatus.PERMANENT_FAILURE;
        }
    }
}
