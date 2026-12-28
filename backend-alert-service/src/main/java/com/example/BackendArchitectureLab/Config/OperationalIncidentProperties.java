package com.example.BackendArchitectureLab.Config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "operational.incident")
public class OperationalIncidentProperties {

    private String managementBaseUrl = "http://localhost:8000/api/incidents";
    private String discordWebhookUrl = "";
    private int discordConnectTimeoutMs = 5000;
    private int discordRequestTimeoutMs = 10000;
    private int notificationMaxAttempts = 4;
    private long notificationBaseBackoffMs = 5000L;
    private long unacknowledgedDigestIntervalMs = 30L * 60L * 1000L;
    private long acknowledgedDigestIntervalMs = 24L * 60L * 60L * 1000L;
    private long cacheStatsWindowMs = 10L * 60L * 1000L;
    private int cacheStatsNotifyThreshold = 5;
    private int maxSamplesPerIncident = 10;
    private int maxSampleChars = 2048;
    private int maxDltPayloadBytes = 4096;
    private int maxDltRecords = 2000;
    private int dltRetentionDays = 7;
    private int sampleAndAttemptRetentionDays = 30;
    private int resolvedIncidentRetentionDays = 90;
    private int cleanupBatchSize = 100;
    private Map<String, String> reporterTokens = new HashMap<>();
}
