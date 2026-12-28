package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentOutboxDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentOutboxService;
import com.example.BackendArchitectureLab.Util.OperationalDiagnosticSanitizer;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient.DeliveryOutcome;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient.OutcomeStatus;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 來源服務本地維運事件待報 Outbox 服務實作。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperationalIncidentOutboxService implements IOperationalIncidentOutboxService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_REPORTING = "REPORTING";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_REPORTED = "REPORTED";
    public static final String STATUS_AUTH_BLOCKED = "AUTH_BLOCKED";

    private static final int BATCH_SIZE = 20;
    private static final int PURGE_MAX_BATCHES = 5;
    private static final long LEASE_MILLIS = 60_000L;
    private static final long BASE_BACKOFF_MILLIS = 15_000L;
    private static final long MAX_BACKOFF_MILLIS = 1_800_000L;

    private final IOperationalIncidentOutboxDataAccess outboxDataAccess;
    private final OperationalIncidentReporterClient reporterClient;
    private final TransactionExecutor transactionExecutor;
    private final Clock clock;

    @Value("${operational.reporter.reported-retention-days:30}")
    private int reportedRetentionDays = 30;

    @Override
    public void enqueueInCurrentTransaction(
            String sourceEventId,
            String incidentType,
            String errorCode,
            String faultScope,
            String summary,
            String diagnosticSample,
            Date occurredAt) {
        String normalizedEventId = OperationalDiagnosticSanitizer.sanitize(sourceEventId, 255);
        if (normalizedEventId == null || normalizedEventId.isBlank()) {
            throw new IllegalArgumentException("sourceEventId must not be blank");
        }
        if (outboxDataAccess.findBySourceEventId(normalizedEventId).isPresent()) {
            return;
        }
        Date now = Date.from(clock.instant());
        OperationalIncidentOutbox entity = new OperationalIncidentOutbox();
        entity.setSourceEventId(normalizedEventId);
        entity.setIncidentType(OperationalDiagnosticSanitizer.normalizeIncidentType(incidentType));
        entity.setErrorCode(OperationalDiagnosticSanitizer.normalizeErrorCode(errorCode));
        entity.setFaultScope(OperationalDiagnosticSanitizer.normalizeFaultScope(faultScope));
        entity.setSummary(defaultSummary(
                OperationalDiagnosticSanitizer.sanitize(summary, OperationalDiagnosticSanitizer.DEFAULT_SUMMARY_MAX_CHARS)));
        entity.setDiagnosticSample(OperationalDiagnosticSanitizer.sanitize(
                diagnosticSample, OperationalDiagnosticSanitizer.DEFAULT_SAMPLE_MAX_CHARS));
        entity.setOccurredAt(occurredAt != null ? occurredAt : now);
        entity.setStatus(STATUS_PENDING);
        entity.setAttemptCount(0);
        entity.setNextAttemptAt(now);
        outboxDataAccess.save(entity);
    }

    @Override
    public int dispatchPendingOutbox() {
        if (!reporterClient.isConfigured()) {
            return 0;
        }
        Date claimTime = Date.from(clock.instant());
        List<ClaimedOutbox> claimedItems = transactionExecutor.executeWritable(
                () -> claimBatch(claimTime));
        int reportedCount = 0;
        for (ClaimedOutbox item : claimedItems) {
            DeliveryOutcome outcome = reporterClient.report(item.payload());
            boolean reported = transactionExecutor.executeWritable(
                    () -> finalizeClaim(item, outcome));
            if (reported) {
                reportedCount++;
            }
        }
        return reportedCount;
    }

    @Override
    public int purgeReportedOutbox() {
        int days = reportedRetentionDays > 0 ? reportedRetentionDays : 30;
        Date cutoff = Date.from(clock.instant().minus(Duration.ofDays(days)));
        int totalDeleted = 0;
        for (int batch = 0; batch < PURGE_MAX_BATCHES; batch++) {
            int deleted = transactionExecutor.executeWritable(
                    () -> outboxDataAccess.purgeReportedBefore(cutoff, BATCH_SIZE));
            totalDeleted += deleted;
            if (deleted < BATCH_SIZE) {
                break;
            }
        }
        return totalDeleted;
    }

    private List<ClaimedOutbox> claimBatch(Date now) {
        List<OperationalIncidentOutbox> candidates = outboxDataAccess.findClaimable(
                now, PageRequest.of(0, BATCH_SIZE));
        List<ClaimedOutbox> claimed = new ArrayList<>(candidates.size());
        Date leaseUntil = new Date(now.getTime() + LEASE_MILLIS);
        for (OperationalIncidentOutbox item : candidates) {
            UUID claimId = UUID.randomUUID();
            item.setStatus(STATUS_REPORTING);
            item.setClaimId(claimId);
            item.setLeaseExpiresAt(leaseUntil);
            outboxDataAccess.save(item);
            IncidentReportRequest payload = IncidentReportRequest.builder()
                    .sourceEventKey(item.getSourceEventId())
                    .incidentType(item.getIncidentType())
                    .errorCode(item.getErrorCode())
                    .faultScope(item.getFaultScope())
                    .summary(item.getSummary())
                    .diagnosticSample(item.getDiagnosticSample())
                    .occurredAt(item.getOccurredAt())
                    .build();
            claimed.add(new ClaimedOutbox(item.getId(), claimId, payload));
        }
        return claimed;
    }

    private boolean finalizeClaim(ClaimedOutbox claimed, DeliveryOutcome outcome) {
        OperationalIncidentOutbox current = outboxDataAccess.findById(claimed.id()).orElse(null);
        if (current == null
                || !STATUS_REPORTING.equals(current.getStatus())
                || !Objects.equals(current.getClaimId(), claimed.claimId())) {
            return false;
        }
        Date finishTime = Date.from(clock.instant());
        current.setClaimId(null);
        current.setLeaseExpiresAt(null);
        int attempts = current.getAttemptCount() + 1;
        current.setAttemptCount(attempts);
        if (outcome.status() == OutcomeStatus.DELIVERED) {
            current.setStatus(STATUS_REPORTED);
            current.setReportedAt(finishTime);
            current.setLastError(null);
            outboxDataAccess.save(current);
            return true;
        }
        current.setLastError(OperationalDiagnosticSanitizer.sanitize(outcome.errorMessage(), 500));
        if (outcome.status() == OutcomeStatus.PERMANENT_FAILURE) {
            current.setStatus(STATUS_AUTH_BLOCKED);
            outboxDataAccess.save(current);
            log.error("維運事件 Outbox 回報遭拒絕或憑證錯誤，保留待人工處理: sourceEventId={}, reason={}",
                    current.getSourceEventId(), current.getLastError());
            return false;
        }
        current.setStatus(STATUS_FAILED);
        long delayMs = outcome.retryAfterSeconds() > 0
                ? Math.min(outcome.retryAfterSeconds() * 1000L, MAX_BACKOFF_MILLIS)
                : computeBackoffMillis(attempts);
        current.setNextAttemptAt(new Date(finishTime.getTime() + delayMs));
        outboxDataAccess.save(current);
        return false;
    }

    private long computeBackoffMillis(int attempts) {
        int shift = Math.min(Math.max(0, attempts - 1), 8);
        long candidate = BASE_BACKOFF_MILLIS * (1L << shift);
        return Math.min(candidate, MAX_BACKOFF_MILLIS);
    }

    private String defaultSummary(String summary) {
        return (summary == null || summary.isBlank()) ? "來源服務背景處理已達終態失敗" : summary;
    }

    private record ClaimedOutbox(UUID id, UUID claimId, IncidentReportRequest payload) {
    }
}
