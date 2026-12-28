package com.example.BackendArchitectureLab.Service.Discord;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Slf4j
@Component
public class DiscordWebhookNotifier {

    private final HttpClient httpClient;
    private final Duration requestTimeout;

    public DiscordWebhookNotifier(
            @Value("${discord.webhook.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${discord.webhook.request-timeout-ms:10000}") int requestTimeoutMs) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(1, connectTimeoutMs)))
                .build();
        this.requestTimeout = Duration.ofMillis(Math.max(1, requestTimeoutMs));
    }

    public void send(String webhookUrl, String message, String username) {
        if (webhookUrl == null || webhookUrl.isBlank()) {
            log.warn("略過 Discord Webhook 發送：未提供 webhookUrl");
            return;
        }
        try {
            String safeMessage = message == null ? "" : message;
            String safeUsername = username == null ? "BackendLab" : username;
            String json = "{\"content\":\"" + escapeJson(safeMessage)
                    + "\",\"username\":\"" + escapeJson(safeUsername) + "\"}";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(requestTimeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();
            httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .whenComplete((response, error) -> {
                        if (error != null) {
                            log.warn("Discord Webhook 發送失敗 (target={}, error={})",
                                    maskWebhookUrl(webhookUrl), error.getClass().getSimpleName());
                        } else if (response != null && (response.statusCode() < 200 || response.statusCode() >= 300)) {
                            log.warn("Discord Webhook 回應非成功狀態碼 (target={}, status={})",
                                    maskWebhookUrl(webhookUrl), response.statusCode());
                        }
                    });
        } catch (Exception ex) {
            log.warn("Discord Webhook 請求建立失敗 (target={}, error={})",
                    maskWebhookUrl(webhookUrl), ex.getClass().getSimpleName());
        }
    }

    static String maskWebhookUrl(String webhookUrl) {
        try {
            URI uri = URI.create(webhookUrl);
            String host = uri.getHost() != null ? uri.getHost() : "unknown-host";
            return uri.getScheme() + "://" + host + "/***";
        } catch (Exception ignored) {
            return "invalid-webhook-uri";
        }
    }

    private String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
