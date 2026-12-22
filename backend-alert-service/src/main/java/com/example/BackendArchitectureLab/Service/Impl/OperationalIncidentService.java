package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Config.OperationalIncidentProperties;
import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.example.BackendArchitectureLab.Entity.OperationalDeadLetterRecord;
import com.example.BackendArchitectureLab.Entity.OperationalIncident;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentAuditLog;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentDedup;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentSample;
import com.example.BackendArchitectureLab.Entity.OperationalNotificationAttempt;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import com.example.BackendArchitectureLab.Util.ChunkedSseStreamHelper;
import com.example.BackendArchitectureLab.Util.OperationalDiagnosticSanitizer;
import com.example.BackendArchitectureLab.Util.OperationalDiagnosticSanitizer.BoundedBytes;
import com.example.BackendArchitectureLab.Util.OperationalDiscordClient;
import com.example.BackendArchitectureLab.Util.OperationalDiscordClient.DeliveryOutcome;
import com.example.BackendArchitectureLab.Util.OperationalDiscordClient.OutcomeKind;
import com.example.BackendArchitectureLab.Util.OperationalReporterTokenAuthenticator;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentDetailVo;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import com.example.BackendArchitectureLab.WebSocket.IncidentReactiveSink;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OperationalIncidentService implements IOperationalIncidentService {

    public static final String LOCAL_ALERT_SOURCE = "alert-service";
    public static final String TYPE_SOCKET_SEND_DLT = "SOCKET_SEND_DLT";
    public static final String TYPE_CACHE_STATS_DLT = "CACHE_STATS_DLT";

    private static final long MAX_BACKOFF_MS = 15L * 60L * 1000L;

    private final IOperationalIncidentDataAccess dataAccess;
    private final OperationalIncidentProperties properties;
    private final OperationalDiscordClient discordClient;
    private final IncidentReactiveSink incidentReactiveSink;
    private final OperationalReporterTokenAuthenticator tokenAuthenticator;
    private final TransactionExecutor transactionExecutor;
    private final Clock clock;

    @Override
    public OperationalIncidentVo authenticateAndIngestReport(String rawToken, IncidentReportRequest request) {
        String verifiedSource = tokenAuthenticator.authenticateSourceService(rawToken);
        return ingestReport(verifiedSource, request);
    }

    @Override
    public OperationalIncidentVo ingestReport(String verifiedSourceService, IncidentReportRequest request) {
        if (!StringUtils.hasText(verifiedSourceService)) {
            throw new IllegalArgumentException("來源服務名稱不可為空");
        }
        if (request == null || !StringUtils.hasText(request.getSourceEventKey())) {
            throw new IllegalArgumentException("來源事件識別碼不可為空");
        }
        String cleanSource = verifiedSourceService.trim().toLowerCase(Locale.ROOT);
        String sourceEventId = request.getSourceEventKey().trim();
        String incidentType = OperationalDiagnosticSanitizer.normalizeIncidentType(request.getIncidentType());
        String errorCode = OperationalDiagnosticSanitizer.normalizeErrorCode(request.getErrorCode());
        String faultScope = OperationalDiagnosticSanitizer.normalizeFaultScope(request.getFaultScope());
        String sanitizedSummary = OperationalDiagnosticSanitizer.redactAndTruncate(
                request.getSummary(), 500
        );
        if (!StringUtils.hasText(sanitizedSummary)) {
            sanitizedSummary = incidentType + " (" + errorCode + ")";
        }
        String sanitizedSample = OperationalDiagnosticSanitizer.redactAndTruncate(
                request.getDiagnosticSample(), properties.getMaxSampleChars()
        );
        Date now = currentDate();
        Date occurredAt = request.getOccurredAt() != null ? request.getOccurredAt() : now;

        String finalSummary = sanitizedSummary;
        IntakeOutcome outcome = transactionExecutor.executeWritable(() ->
                persistIncidentIntake(
                        cleanSource,
                        sourceEventId,
                        incidentType,
                        errorCode,
                        faultScope,
                        finalSummary,
                        sanitizedSample,
                        occurredAt,
                        now,
                        null
                )
        );
        afterIntakeCommitted(outcome);
        return outcome.incidentVo();
    }

    @Override
    public OperationalIncidentVo ingestLocalDeadLetter(
            String dltTopic,
            String originalTopic,
            int partitionNum,
            long recordOffset,
            String rawErrorCode,
            String rawHeadersSummary,
            byte[] rawPayload
    ) {
        String safeDltTopic = StringUtils.hasText(dltTopic) ? dltTopic.trim() : "unknown.DLT";
        String safeOriginalTopic = StringUtils.hasText(originalTopic)
                ? originalTopic.trim()
                : safeDltTopic.replaceFirst("\\.DLT$", "");
        String dedupKey = "dlt:" + safeDltTopic + ":" + partitionNum + ":" + recordOffset;
        String incidentType = "cache-stats.DLT".equalsIgnoreCase(safeDltTopic)
                || "cache-stats".equalsIgnoreCase(safeOriginalTopic)
                ? TYPE_CACHE_STATS_DLT
                : TYPE_SOCKET_SEND_DLT;
        String errorCode = OperationalDiagnosticSanitizer.normalizeErrorCode(rawErrorCode);
        String faultScope = OperationalDiagnosticSanitizer.normalizeFaultScope(safeOriginalTopic);
        BoundedBytes bounded = OperationalDiagnosticSanitizer.boundBytes(
                rawPayload, properties.getMaxDltPayloadBytes()
        );
        String sanitizedHeaders = OperationalDiagnosticSanitizer.redactAndTruncate(
                rawHeadersSummary, OperationalDiagnosticSanitizer.DEFAULT_HEADERS_MAX_CHARS
        );
        String preview = OperationalDiagnosticSanitizer.previewBytesSafely(
                bounded.data(), Math.min(512, properties.getMaxSampleChars())
        );
        String sampleText = buildDltDiagnosticSample(
                safeDltTopic, partitionNum, recordOffset, errorCode,
                bounded.originalSize(), bounded.truncated(), sanitizedHeaders, preview
        );
        String summary = safeDltTopic + " 隔離死信訊息（errorCode=" + errorCode + "）";
        Date now = currentDate();

        DeadLetterSeed dltSeed = new DeadLetterSeed(
                dedupKey,
                safeDltTopic,
                safeOriginalTopic,
                partitionNum,
                recordOffset,
                errorCode,
                sanitizedHeaders,
                bounded.data(),
                bounded.truncated()
        );

        IntakeOutcome outcome = transactionExecutor.executeWritable(() ->
                persistIncidentIntake(
                        LOCAL_ALERT_SOURCE,
                        dedupKey,
                        incidentType,
                        errorCode,
                        faultScope,
                        summary,
                        sampleText,
                        now,
                        now,
                        dltSeed
                )
        );
        afterIntakeCommitted(outcome);
        return outcome.incidentVo();
    }

    @Override
    public PageResult<OperationalIncidentVo> searchIncidents(OperationalIncidentSearchQuery query) {
        OperationalIncidentSearchQuery effective = query != null ? query : new OperationalIncidentSearchQuery();
        effective.setSize(Math.min(Math.max(1, effective.getSize()), 100));
        effective.setPage(Math.max(0, effective.getPage()));
        return transactionExecutor.executeReadOnly(() -> {
            Page<OperationalIncident> page = dataAccess.searchIncidents(effective);
            List<OperationalIncidentVo> items = page.getContent().stream()
                    .map(this::toVo)
                    .toList();
            return PageResult.of(page, items);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<OperationalIncidentVo>>> streamIncidents(int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "operationalIncidents",
                chunkSize,
                (pageIndex, effectiveChunk) -> transactionExecutor.executeReadOnly(() ->
                        dataAccess.findIncidentsPage(
                                PageRequest.of(pageIndex, effectiveChunk, Sort.by(Sort.Direction.DESC, "lastOccurredAt"))
                        ).map(this::toVo)
                )
        );
    }

    @Override
    public OperationalIncidentDetailVo getIncidentDetail(UUID id) {
        return transactionExecutor.executeReadOnly(() -> {
            OperationalIncident incident = dataAccess.findIncidentById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("找不到指定的維運事件: " + id));
            int sampleLimit = Math.max(1, properties.getMaxSamplesPerIncident());
            List<OperationalIncidentDetailVo.SampleItemVo> samples = dataAccess.findSamples(id, sampleLimit)
                    .stream()
                    .map(s -> OperationalIncidentDetailVo.SampleItemVo.builder()
                            .id(s.getId())
                            .sourceEventKey(s.getSourceEventId())
                            .sanitizedSample(s.getSanitizedSample())
                            .capturedAt(s.getCapturedAt())
                            .build())
                    .toList();
            List<OperationalIncidentDetailVo.NotificationAttemptVo> attempts = dataAccess
                    .findNotificationAttempts(id, 30)
                    .stream()
                    .map(this::toAttemptVo)
                    .toList();
            List<OperationalIncidentDetailVo.DeadLetterSummaryVo> deadLetters = dataAccess
                    .findDeadLettersByIncidentId(id, 30)
                    .stream()
                    .map(d -> OperationalIncidentDetailVo.DeadLetterSummaryVo.builder()
                            .id(d.getId())
                            .dltTopic(d.getDltTopic())
                            .originalTopic(d.getOriginalTopic())
                            .partitionNum(d.getPartitionNum())
                            .recordOffset(d.getRecordOffset())
                            .errorCode(d.getErrorCode())
                            .payloadTruncated(d.isPayloadTruncated())
                            .payloadSizeBytes(d.getRawPayload() != null ? d.getRawPayload().length : 0)
                            .receivedAt(d.getReceivedAt())
                            .build())
                    .toList();
            List<OperationalIncidentDetailVo.AuditLogVo> audits = dataAccess.findAuditLogs(id, 30)
                    .stream()
                    .map(a -> OperationalIncidentDetailVo.AuditLogVo.builder()
                            .id(a.getId())
                            .action(a.getAction())
                            .operatorName(a.getOperatorId())
                            .note(a.getNote())
                            .createdAt(a.getCreatedAt())
                            .build())
                    .toList();
            return OperationalIncidentDetailVo.builder()
                    .incident(toVo(incident))
                    .samples(samples)
                    .notificationAttempts(attempts)
                    .deadLetterRecords(deadLetters)
                    .auditLogs(audits)
                    .build();
        });
    }

    @Override
    public OperationalIncidentVo acknowledgeIncident(UUID id, String operatorId, String note) {
        String actor = normalizeActor(operatorId);
        String cleanNote = OperationalDiagnosticSanitizer.redactAndTruncate(note, 500);
        Date now = currentDate();
        OperationalIncidentVo updated = transactionExecutor.executeWritable(() -> {
            OperationalIncident incident = dataAccess.findIncidentById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("找不到指定的維運事件: " + id));
            incident.setAcknowledged(true);
            incident.setAcknowledgedBy(actor);
            incident.setAcknowledgedAt(now);
            OperationalIncident saved = dataAccess.saveIncident(incident);
            dataAccess.saveAuditLog(OperationalIncidentAuditLog.builder()
                    .incidentId(saved.getId())
                    .action("ACKNOWLEDGE")
                    .operatorId(actor)
                    .note(cleanNote)
                    .createdAt(now)
                    .build());
            return toVo(saved);
        });
        emitToWebSocketSafely(updated);
        return updated;
    }

    @Override
    public OperationalIncidentVo resolveIncident(UUID id, String operatorId, String note) {
        String actor = normalizeActor(operatorId);
        String cleanNote = OperationalDiagnosticSanitizer.redactAndTruncate(note, 500);
        Date now = currentDate();
        OperationalIncidentVo updated = transactionExecutor.executeWritable(() -> {
            OperationalIncident incident = dataAccess.findIncidentById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("找不到指定的維運事件: " + id));
            incident.setStatus("RESOLVED");
            incident.setResolvedBy(actor);
            incident.setResolvedAt(now);
            incident.setResolutionNote(cleanNote);
            incident.setUnnotifiedCount(0L);
            OperationalIncident saved = dataAccess.saveIncident(incident);
            dataAccess.saveAuditLog(OperationalIncidentAuditLog.builder()
                    .incidentId(saved.getId())
                    .action("RESOLVE")
                    .operatorId(actor)
                    .note(cleanNote)
                    .createdAt(now)
                    .build());
            return toVo(saved);
        });
        emitToWebSocketSafely(updated);
        return updated;
    }

    @Override
    public OperationalIncidentDetailVo.NotificationAttemptVo resendNotification(
            UUID id,
            String operatorId,
            String note
    ) {
        String actor = normalizeActor(operatorId);
        String cleanNote = OperationalDiagnosticSanitizer.redactAndTruncate(note, 500);
        Date now = currentDate();
        OperationalNotificationAttempt created = transactionExecutor.executeWritable(() -> {
            OperationalIncident incident = dataAccess.findIncidentById(id)
                    .orElseThrow(() -> new ResourceNotFoundException("找不到指定的維運事件: " + id));
            OperationalNotificationAttempt attempt = enqueueNotificationAttempt(
                    incident, "MANUAL_RESEND", now
            );
            incident.setLastNotifiedAt(now);
            incident.setUnnotifiedCount(0L);
            dataAccess.saveIncident(incident);
            dataAccess.saveAuditLog(OperationalIncidentAuditLog.builder()
                    .incidentId(incident.getId())
                    .action("RESEND_NOTIFICATION")
                    .operatorId(actor)
                    .note(cleanNote)
                    .createdAt(now)
                    .build());
            return attempt;
        });
        dispatchDueNotifications();
        return transactionExecutor.executeReadOnly(() ->
                dataAccess.findNotificationAttemptById(created.getId())
                        .map(this::toAttemptVo)
                        .orElseGet(() -> toAttemptVo(created))
        );
    }

    @Override
    public int scheduleDueDigests() {
        Date now = currentDate();
        long nowMs = now.getTime();
        return transactionExecutor.executeWritable(() -> {
            List<OperationalIncident> candidates = dataAccess.findOpenWithPendingDigest(50);
            int scheduled = 0;
            for (OperationalIncident incident : candidates) {
                if (shouldSchedulePeriodicDigest(incident, nowMs)
                        && !dataAccess.hasActiveNotificationAttempt(incident.getId())) {
                    enqueueNotificationAttempt(incident, "DIGEST", now);
                    incident.setLastNotifiedAt(now);
                    incident.setUnnotifiedCount(0L);
                    dataAccess.saveIncident(incident);
                    scheduled++;
                }
            }
            return scheduled;
        });
    }

    @Override
    public int dispatchDueNotifications() {
        scheduleDueDigests();
        Date now = currentDate();
        List<ClaimedAttempt> claimedBatch = transactionExecutor.executeWritable(() ->
                claimDueNotificationAttempts(now)
        );
        int processed = 0;
        for (ClaimedAttempt claimed : claimedBatch) {
            if (claimed.alreadyHandledDisabled()) {
                processed++;
                continue;
            }
            DeliveryOutcome outcome = discordClient.sendSummaryMessage(claimed.discordMessage());
            Date completedAt = currentDate();
            transactionExecutor.runWritable(() ->
                    applyDeliveryOutcome(claimed.attemptId(), outcome, completedAt)
            );
            processed++;
        }
        return processed;
    }

    @Override
    public PurgeSummary purgeExpiredRecords() {
        Instant now = clock.instant();
        int batchSize = Math.max(10, properties.getCleanupBatchSize());
        Date sampleAndAttemptCutoff = Date.from(
                now.minus(Math.max(1, properties.getSampleAndAttemptRetentionDays()), ChronoUnit.DAYS)
        );
        Date dltCutoff = Date.from(
                now.minus(Math.max(1, properties.getDltRetentionDays()), ChronoUnit.DAYS)
        );
        Date resolvedCutoff = Date.from(
                now.minus(Math.max(1, properties.getResolvedIncidentRetentionDays()), ChronoUnit.DAYS)
        );

        int purgedSamples = transactionExecutor.executeWritable(() ->
                dataAccess.purgeExpiredSamples(sampleAndAttemptCutoff, batchSize)
        );
        int purgedAttempts = transactionExecutor.executeWritable(() ->
                dataAccess.purgeExpiredTerminalAttempts(sampleAndAttemptCutoff, batchSize)
        );
        int purgedDlt = transactionExecutor.executeWritable(() ->
                dataAccess.purgeExpiredDeadLetters(dltCutoff, properties.getMaxDltRecords(), batchSize)
        );
        int purgedResolved = transactionExecutor.executeWritable(() ->
                dataAccess.purgeExpiredResolvedIncidents(resolvedCutoff, batchSize)
        );
        return new PurgeSummary(purgedSamples, purgedAttempts, purgedDlt, purgedResolved);
    }

    private IntakeOutcome persistIncidentIntake(
            String sourceService,
            String sourceEventId,
            String incidentType,
            String errorCode,
            String faultScope,
            String summary,
            String sanitizedSample,
            Date occurredAt,
            Date now,
            DeadLetterSeed dltSeed
    ) {
        Optional<OperationalIncidentDedup> existingDedup = dataAccess.findDedup(sourceService, sourceEventId);
        if (existingDedup.isPresent()) {
            UUID existingIncidentId = existingDedup.get().getIncidentId();
            OperationalIncident existingIncident = dataAccess.findIncidentById(existingIncidentId)
                    .orElseGet(() -> buildDetachedFallback(existingIncidentId, sourceService, incidentType, errorCode, faultScope, summary, now));
            if (dltSeed != null && dataAccess.findDeadLetterByDedupKey(dltSeed.dedupKey()).isEmpty()) {
                persistDeadLetterRow(dltSeed, existingIncident.getId(), now);
            }
            return new IntakeOutcome(toVo(existingIncident), true, false);
        }

        String groupKey = sourceService + "|" + incidentType + "|" + errorCode + "|" + faultScope;
        Optional<OperationalIncident> openOpt = dataAccess.findOpenByGroupKey(groupKey);
        OperationalIncident incident;
        if (openOpt.isPresent()) {
            incident = openOpt.get();
            incident.setOccurrenceCount(incident.getOccurrenceCount() + 1L);
            incident.setUnnotifiedCount(incident.getUnnotifiedCount() + 1L);
            incident.setLastOccurredAt(occurredAt);
            incident.setSummary(summary);
            updateWindowCounter(incident, now);
        } else {
            int nextRound = dataAccess.findLatestByGroupKey(groupKey)
                    .map(prev -> prev.getRoundNumber() + 1)
                    .orElse(1);
            incident = new OperationalIncident();
            incident.setGroupKey(groupKey);
            incident.setRoundNumber(nextRound);
            incident.setIncidentCode(generateIncidentCode(groupKey, nextRound));
            incident.setSourceService(sourceService);
            incident.setIncidentType(incidentType);
            incident.setErrorCode(errorCode);
            incident.setFaultScope(faultScope);
            incident.setStatus("OPEN");
            incident.setAcknowledged(false);
            incident.setSummary(summary);
            incident.setOccurrenceCount(1L);
            incident.setUnnotifiedCount(1L);
            incident.setWindowStartedAt(now);
            incident.setWindowOccurrenceCount(1);
            incident.setFirstOccurredAt(occurredAt);
            incident.setLastOccurredAt(occurredAt);
        }

        OperationalIncident savedIncident = dataAccess.saveIncident(incident);

        try {
            OperationalIncidentDedup dedup = new OperationalIncidentDedup();
            dedup.setSourceService(sourceService);
            dedup.setSourceEventId(sourceEventId);
            dedup.setIncidentId(savedIncident.getId());
            dedup.setReceivedAt(now);
            dataAccess.saveDedup(dedup);
        } catch (DataIntegrityViolationException duplicateEx) {
            log.debug("偵測到併發重複維運事件回報，略過重複計數: {}:{}", sourceService, sourceEventId);
            return new IntakeOutcome(toVo(savedIncident), true, false);
        }

        if (dltSeed != null && dataAccess.findDeadLetterByDedupKey(dltSeed.dedupKey()).isEmpty()) {
            persistDeadLetterRow(dltSeed, savedIncident.getId(), now);
        }

        if (StringUtils.hasText(sanitizedSample)
                && dataAccess.countSamples(savedIncident.getId()) < properties.getMaxSamplesPerIncident()) {
            dataAccess.saveSample(OperationalIncidentSample.builder()
                    .incidentId(savedIncident.getId())
                    .sourceEventId(sourceEventId)
                    .sanitizedSample(sanitizedSample)
                    .capturedAt(now)
                    .build());
        }

        boolean notificationQueued = evaluateAndQueueNotification(savedIncident, now);
        if (notificationQueued) {
            savedIncident = dataAccess.saveIncident(savedIncident);
        }
        return new IntakeOutcome(toVo(savedIncident), false, notificationQueued);
    }

    private void persistDeadLetterRow(DeadLetterSeed seed, UUID incidentId, Date now) {
        dataAccess.saveDeadLetter(OperationalDeadLetterRecord.builder()
                .dedupKey(seed.dedupKey())
                .incidentId(incidentId)
                .dltTopic(seed.dltTopic())
                .originalTopic(seed.originalTopic())
                .partitionNum(seed.partitionNum())
                .recordOffset(seed.recordOffset())
                .errorCode(seed.errorCode())
                .headersSummary(seed.headersSummary())
                .rawPayload(seed.rawPayload())
                .payloadTruncated(seed.payloadTruncated())
                .receivedAt(now)
                .build());
    }

    private void updateWindowCounter(OperationalIncident incident, Date now) {
        Date started = incident.getWindowStartedAt();
        long windowMs = Math.max(1000L, properties.getCacheStatsWindowMs());
        if (started == null || (now.getTime() - started.getTime()) >= windowMs) {
            incident.setWindowStartedAt(now);
            incident.setWindowOccurrenceCount(1);
        } else {
            incident.setWindowOccurrenceCount(incident.getWindowOccurrenceCount() + 1);
        }
    }

    private boolean evaluateAndQueueNotification(OperationalIncident incident, Date now) {
        if (dataAccess.hasActiveNotificationAttempt(incident.getId())) {
            return false;
        }
        boolean isCacheStats = TYPE_CACHE_STATS_DLT.equalsIgnoreCase(incident.getIncidentType());
        if (incident.getLastNotifiedAt() == null) {
            if (isCacheStats && incident.getWindowOccurrenceCount() < Math.max(2, properties.getCacheStatsNotifyThreshold())) {
                return false;
            }
            enqueueNotificationAttempt(incident, "INITIAL", now);
            incident.setLastNotifiedAt(now);
            incident.setUnnotifiedCount(0L);
            return true;
        }
        if (incident.getUnnotifiedCount() <= 0L) {
            return false;
        }
        if (isCacheStats && incident.getUnnotifiedCount() < Math.max(2, properties.getCacheStatsNotifyThreshold())) {
            return false;
        }
        long requiredIntervalMs = incident.isAcknowledged()
                ? Math.max(1000L, properties.getAcknowledgedDigestIntervalMs())
                : Math.max(1000L, properties.getUnacknowledgedDigestIntervalMs());
        long elapsedMs = now.getTime() - incident.getLastNotifiedAt().getTime();
        if (elapsedMs < requiredIntervalMs) {
            return false;
        }
        enqueueNotificationAttempt(incident, "DIGEST", now);
        incident.setLastNotifiedAt(now);
        incident.setUnnotifiedCount(0L);
        return true;
    }

    private boolean shouldSchedulePeriodicDigest(OperationalIncident incident, long nowMs) {
        if (incident.getUnnotifiedCount() <= 0L) {
            return false;
        }
        boolean isCacheStats = TYPE_CACHE_STATS_DLT.equalsIgnoreCase(incident.getIncidentType());
        if (isCacheStats) {
            if (incident.getLastNotifiedAt() == null) {
                return incident.getWindowOccurrenceCount() >= Math.max(2, properties.getCacheStatsNotifyThreshold());
            }
            if (incident.getUnnotifiedCount() < Math.max(2, properties.getCacheStatsNotifyThreshold())) {
                return false;
            }
        } else if (incident.getLastNotifiedAt() == null) {
            return true;
        }
        long requiredIntervalMs = incident.isAcknowledged()
                ? Math.max(1000L, properties.getAcknowledgedDigestIntervalMs())
                : Math.max(1000L, properties.getUnacknowledgedDigestIntervalMs());
        return (nowMs - incident.getLastNotifiedAt().getTime()) >= requiredIntervalMs;
    }

    private OperationalNotificationAttempt enqueueNotificationAttempt(
            OperationalIncident incident,
            String triggerType,
            Date now
    ) {
        String message = formatConciseDiscordSummary(incident, triggerType);
        return dataAccess.saveNotificationAttempt(OperationalNotificationAttempt.builder()
                .incidentId(incident.getId())
                .incidentCode(incident.getIncidentCode())
                .channel("DISCORD")
                .triggerType(triggerType)
                .status("PENDING")
                .attemptCount(0)
                .nextAttemptAt(now)
                .snapshotCount(incident.getOccurrenceCount())
                .payloadSummary(message)
                .createdAt(now)
                .updatedAt(now)
                .build());
    }

    private List<ClaimedAttempt> claimDueNotificationAttempts(Date now) {
        List<OperationalNotificationAttempt> dueList = dataAccess.findDueNotificationAttempts(now, 20);
        boolean webhookEnabled = discordClient.isEnabled();
        return dueList.stream().map(attempt -> {
            if (!webhookEnabled) {
                attempt.setStatus("SKIPPED_DISABLED");
                attempt.setLastError("Discord Webhook 未啟用");
                attempt.setUpdatedAt(now);
                dataAccess.saveNotificationAttempt(attempt);
                return new ClaimedAttempt(attempt.getId(), attempt.getPayloadSummary(), true);
            }
            attempt.setStatus("SENDING");
            attempt.setAttemptCount(attempt.getAttemptCount() + 1);
            attempt.setUpdatedAt(now);
            dataAccess.saveNotificationAttempt(attempt);
            return new ClaimedAttempt(attempt.getId(), attempt.getPayloadSummary(), false);
        }).toList();
    }

    private void applyDeliveryOutcome(UUID attemptId, DeliveryOutcome outcome, Date now) {
        Optional<OperationalNotificationAttempt> opt = dataAccess.findNotificationAttemptById(attemptId);
        if (opt.isEmpty()) {
            return;
        }
        OperationalNotificationAttempt attempt = opt.get();
        attempt.setLastHttpStatus(outcome.httpStatus() > 0 ? outcome.httpStatus() : null);
        attempt.setLastError(outcome.errorSummary());
        attempt.setUpdatedAt(now);

        if (outcome.kind() == OutcomeKind.DELIVERED) {
            attempt.setStatus("SENT");
            dataAccess.saveNotificationAttempt(attempt);
            return;
        }
        if (outcome.kind() == OutcomeKind.DISABLED) {
            attempt.setStatus("SKIPPED_DISABLED");
            dataAccess.saveNotificationAttempt(attempt);
            return;
        }
        if (outcome.kind() == OutcomeKind.PERMANENT_FAILURE) {
            attempt.setStatus("PERMANENT_FAILED");
            dataAccess.saveNotificationAttempt(attempt);
            return;
        }

        int maxAttempts = Math.max(1, properties.getNotificationMaxAttempts());
        if (attempt.getAttemptCount() >= maxAttempts) {
            attempt.setStatus("EXHAUSTED");
            dataAccess.saveNotificationAttempt(attempt);
            return;
        }

        long delayMs;
        if (outcome.kind() == OutcomeKind.RATE_LIMITED && outcome.retryAfterMs() > 0L) {
            delayMs = Math.min(MAX_BACKOFF_MS, Math.max(1000L, outcome.retryAfterMs()));
        } else {
            long base = Math.max(1000L, properties.getNotificationBaseBackoffMs());
            int shift = Math.min(10, Math.max(0, attempt.getAttemptCount() - 1));
            delayMs = Math.min(MAX_BACKOFF_MS, base * (1L << shift));
        }
        attempt.setStatus("RETRY_SCHEDULED");
        attempt.setNextAttemptAt(new Date(now.getTime() + delayMs));
        dataAccess.saveNotificationAttempt(attempt);
    }

    private void afterIntakeCommitted(IntakeOutcome outcome) {
        if (!outcome.duplicate()) {
            emitToWebSocketSafely(outcome.incidentVo());
        }
        if (outcome.notificationQueued()) {
            try {
                dispatchDueNotifications();
            } catch (Exception ex) {
                log.warn("維運通知即時派發未完成，將由背景排程續行處理: {}", ex.getMessage());
            }
        }
    }

    private void emitToWebSocketSafely(OperationalIncidentVo vo) {
        try {
            incidentReactiveSink.emit(vo);
        } catch (Exception ex) {
            log.debug("維運收件匣 WebSocket 即時推播略過: {}", ex.getMessage());
        }
    }

    private String formatConciseDiscordSummary(OperationalIncident incident, String triggerType) {
        String baseUrl = StringUtils.hasText(properties.getConsoleBaseUrl())
                ? properties.getConsoleBaseUrl().trim().replaceAll("/+$", "")
                : "http://localhost:8000/api/incidents";
        String ackLabel = incident.isAcknowledged() ? "ACK" : "UNACK";
        String link = baseUrl + "/" + incident.getId();
        return String.format(
                "[%s][%s/%s] %s | source=%s | type=%s | code=%s | scope=%s | count=%d | %s",
                triggerType,
                incident.getStatus(),
                ackLabel,
                incident.getIncidentCode(),
                incident.getSourceService(),
                incident.getIncidentType(),
                incident.getErrorCode(),
                incident.getFaultScope(),
                incident.getOccurrenceCount(),
                link
        );
    }

    private String generateIncidentCode(String groupKey, int roundNumber) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(groupKey.getBytes(StandardCharsets.UTF_8));
            String hex = HexFormat.of().withUpperCase().formatHex(hash, 0, 5);
            return "INC-" + hex + "-R" + roundNumber;
        } catch (Exception ex) {
            String fallback = Integer.toHexString(groupKey.hashCode()).toUpperCase(Locale.ROOT);
            return "INC-" + fallback + "-R" + roundNumber;
        }
    }

    private String buildDltDiagnosticSample(
            String dltTopic,
            int partition,
            long offset,
            String errorCode,
            int originalBytes,
            boolean truncated,
            String sanitizedHeaders,
            String preview
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("dltTopic=").append(dltTopic)
                .append(" partition=").append(partition)
                .append(" offset=").append(offset)
                .append(" errorCode=").append(errorCode)
                .append(" bytes=").append(originalBytes)
                .append(" truncated=").append(truncated);
        if (StringUtils.hasText(sanitizedHeaders)) {
            sb.append(" headers=").append(sanitizedHeaders);
        }
        if (StringUtils.hasText(preview)) {
            sb.append(" payloadPreview=").append(preview);
        }
        return OperationalDiagnosticSanitizer.redactAndTruncate(sb.toString(), properties.getMaxSampleChars());
    }

    private OperationalIncident buildDetachedFallback(
            UUID id,
            String source,
            String type,
            String code,
            String scope,
            String summary,
            Date now
    ) {
        OperationalIncident fallback = new OperationalIncident();
        fallback.setId(id);
        fallback.setIncidentCode("INC-DEDUP");
        fallback.setGroupKey(source + "|" + type + "|" + code + "|" + scope);
        fallback.setRoundNumber(1);
        fallback.setSourceService(source);
        fallback.setIncidentType(type);
        fallback.setErrorCode(code);
        fallback.setFaultScope(scope);
        fallback.setStatus("RESOLVED");
        fallback.setSummary(summary);
        fallback.setFirstOccurredAt(now);
        fallback.setLastOccurredAt(now);
        return fallback;
    }

    private OperationalIncidentVo toVo(OperationalIncident entity) {
        return OperationalIncidentVo.builder()
                .id(entity.getId())
                .incidentCode(entity.getIncidentCode())
                .groupKey(entity.getGroupKey())
                .roundNumber(entity.getRoundNumber())
                .sourceService(entity.getSourceService())
                .incidentType(entity.getIncidentType())
                .errorCode(entity.getErrorCode())
                .faultScope(entity.getFaultScope())
                .status(entity.getStatus())
                .acknowledged(entity.isAcknowledged())
                .acknowledgedBy(entity.getAcknowledgedBy())
                .acknowledgedAt(entity.getAcknowledgedAt())
                .resolvedBy(entity.getResolvedBy())
                .resolvedAt(entity.getResolvedAt())
                .occurrenceCount(entity.getOccurrenceCount())
                .unnotifiedCount(entity.getUnnotifiedCount())
                .firstOccurredAt(entity.getFirstOccurredAt())
                .lastOccurredAt(entity.getLastOccurredAt())
                .lastNotifiedAt(entity.getLastNotifiedAt())
                .latestSummary(entity.getSummary())
                .discordNotificationEnabled(discordClient.isEnabled())
                .build();
    }

    private OperationalIncidentDetailVo.NotificationAttemptVo toAttemptVo(OperationalNotificationAttempt attempt) {
        return OperationalIncidentDetailVo.NotificationAttemptVo.builder()
                .id(attempt.getId())
                .channel(attempt.getChannel())
                .triggerType(attempt.getTriggerType())
                .status(attempt.getStatus())
                .attemptCount(attempt.getAttemptCount())
                .nextAttemptAt(attempt.getNextAttemptAt())
                .lastHttpStatus(attempt.getLastHttpStatus())
                .lastError(attempt.getLastError())
                .createdAt(attempt.getCreatedAt())
                .updatedAt(attempt.getUpdatedAt())
                .build();
    }

    private String normalizeActor(String operatorId) {
        if (StringUtils.hasText(operatorId)) {
            return operatorId.trim();
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && StringUtils.hasText(auth.getName())) {
            return auth.getName().trim();
        }
        return "admin";
    }

    private Date currentDate() {
        return Date.from(clock.instant());
    }

    private record DeadLetterSeed(
            String dedupKey,
            String dltTopic,
            String originalTopic,
            int partitionNum,
            long recordOffset,
            String errorCode,
            String headersSummary,
            byte[] rawPayload,
            boolean payloadTruncated
    ) {
    }

    private record IntakeOutcome(
            OperationalIncidentVo incidentVo,
            boolean duplicate,
            boolean notificationQueued
    ) {
    }

    private record ClaimedAttempt(
            UUID attemptId,
            String discordMessage,
            boolean alreadyHandledDisabled
    ) {
    }
}
