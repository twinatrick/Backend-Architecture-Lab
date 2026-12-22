package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.codec.ServerSentEvent;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommonOperationalUtilitiesTest {

    @Test
    void sanitizerRedactsSecretsNormalizesIdentifiersAndBoundsPayloads() {
        String raw = "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9 password=mySecret123 "
                + "https://discord.com/api/webhooks/123456/secretToken api_key=sk-1234567890abcdef";
        String sanitized = OperationalDiagnosticSanitizer.sanitize(raw, 500);
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"));
        assertFalse(sanitized.contains("mySecret123"));
        assertFalse(sanitized.contains("secretToken"));
        assertFalse(sanitized.contains("sk-1234567890abcdef"));
        assertEquals("", OperationalDiagnosticSanitizer.redactAndTruncate("   ", 64));

        String truncated = OperationalDiagnosticSanitizer.redactAndTruncate("x".repeat(120), 40);
        assertTrue(truncated.length() <= 40);
        assertTrue(truncated.endsWith("...[TRUNCATED]"));

        String codeWithUuid = "RESTORE_FAILED_" + UUID.randomUUID();
        assertEquals("RESTORE_FAILED", OperationalDiagnosticSanitizer.normalizeErrorCode(codeWithUuid));
        assertEquals("UNKNOWN", OperationalDiagnosticSanitizer.normalizeErrorCode("   "));
        assertEquals("UNKNOWN", OperationalDiagnosticSanitizer.normalizeIncidentType(null));
        assertEquals("unknown", OperationalDiagnosticSanitizer.normalizeFaultScope(""));
        assertEquals("socketSend.DLT", OperationalDiagnosticSanitizer.normalizeFaultScope("socketSend.DLT"));

        OperationalDiagnosticSanitizer.BoundedBytes empty = OperationalDiagnosticSanitizer.boundBytes(null, 16);
        assertEquals(0, empty.originalSize());
        assertFalse(empty.truncated());

        OperationalDiagnosticSanitizer.BoundedBytes within = OperationalDiagnosticSanitizer.boundBytes(
                "ok".getBytes(StandardCharsets.UTF_8), 16);
        assertEquals(2, within.data().length);
        assertFalse(within.truncated());

        OperationalDiagnosticSanitizer.BoundedBytes clipped = OperationalDiagnosticSanitizer.boundBytes(
                "0123456789ABCDEF012345".getBytes(StandardCharsets.UTF_8), 8);
        assertEquals(8, clipped.data().length);
        assertEquals(22, clipped.originalSize());
        assertTrue(clipped.truncated());

        String preview = OperationalDiagnosticSanitizer.previewBytesSafely(
                "token=superSecretValue12345".getBytes(StandardCharsets.UTF_8), 120);
        assertFalse(preview.contains("superSecretValue12345"));
        assertEquals("", OperationalDiagnosticSanitizer.previewBytesSafely(new byte[0], 64));
    }

    @Test
    void chunkedSseStreamHelperEmitsPagesAndTerminalErrorEvent() {
        List<ServerSentEvent<List<String>>> events = ChunkedSseStreamHelper.stream(
                "測試清單",
                2,
                (page, size) -> {
                    if (page == 0) {
                        return new PageImpl<>(List.of("a", "b"), PageRequest.of(0, 2), 3);
                    }
                    return new PageImpl<>(List.of("c"), PageRequest.of(1, 2), 3);
                }
        ).collectList().block();

        assertTrue(events != null && events.size() >= 3);
        assertEquals("chunk", events.get(0).event());
        assertEquals(List.of("a", "b"), events.get(0).data());
        assertEquals("complete", events.get(events.size() - 1).event());

        List<ServerSentEvent<List<String>>> failedEvents = ChunkedSseStreamHelper.<String>stream(
                "故障清單",
                5000,
                (page, size) -> {
                    throw new IllegalStateException("db down");
                }
        ).collectList().block();

        assertTrue(failedEvents != null && !failedEvents.isEmpty());
        assertEquals("error", failedEvents.get(failedEvents.size() - 1).event());
    }

    @Test
    void reporterClientHandlesDisabledRateLimitPermanentAndDeliveredResponses() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2026-12-21T00:00:00Z"), ZoneOffset.UTC);
        ObjectMapper mapper = new ObjectMapper();
        IncidentReportRequest request = IncidentReportRequest.builder()
                .sourceEventKey("evt-1")
                .incidentType("COMPENSATION_DEAD")
                .errorCode("MAX_RETRIES")
                .faultScope("compensation-events")
                .summary("補償失敗")
                .diagnosticSample("sample")
                .occurredAt(new Date())
                .build();

        OperationalIncidentReporterClient disabled = new OperationalIncidentReporterClient(
                mapper, "", "", 1000, 1000, clock);
        assertFalse(disabled.isConfigured());
        assertFalse(disabled.report(request).isDelivered());

        assertEquals(45L, OperationalIncidentReporterClient.parseRetryAfterSeconds(
                Optional.of("45"), clock.instant()));
        assertEquals(60L, OperationalIncidentReporterClient.parseRetryAfterSeconds(
                Optional.of("Mon, 21 Dec 2026 00:01:00 GMT"), clock.instant()));
        assertEquals(0L, OperationalIncidentReporterClient.parseRetryAfterSeconds(
                Optional.of("invalid-date"), clock.instant()));

        AtomicInteger mode = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/incidents/inner/report", exchange -> {
            int current = mode.getAndIncrement();
            if (current == 0) {
                exchange.getResponseHeaders().add("Retry-After", "45");
                exchange.sendResponseHeaders(429, -1);
            } else if (current == 1) {
                exchange.sendResponseHeaders(503, -1);
            } else if (current == 2) {
                exchange.sendResponseHeaders(401, -1);
            } else {
                byte[] ok = "{\"code\":200}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, ok.length);
                exchange.getResponseBody().write(ok);
            }
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            OperationalIncidentReporterClient client = new OperationalIncidentReporterClient(
                    mapper, baseUrl, "high-entropy-reporter-secret-token-123456", 2000, 3000, clock);
            assertTrue(client.isConfigured());

            OperationalIncidentReporterClient.DeliveryOutcome rateLimited = client.report(request);
            assertFalse(rateLimited.isDelivered());
            assertEquals(45L, rateLimited.retryAfterSeconds());

            OperationalIncidentReporterClient.DeliveryOutcome retryable503 = client.report(request);
            assertFalse(retryable503.isDelivered());
            assertFalse(retryable503.isPermanentError());

            OperationalIncidentReporterClient.DeliveryOutcome permanent401 = client.report(request);
            assertTrue(permanent401.isPermanentError());
            assertTrue(permanent401.errorMessage().contains("401"));

            OperationalIncidentReporterClient.DeliveryOutcome delivered = client.report(request);
            assertTrue(delivered.isDelivered());
        } finally {
            server.stop(0);
        }
    }
}
