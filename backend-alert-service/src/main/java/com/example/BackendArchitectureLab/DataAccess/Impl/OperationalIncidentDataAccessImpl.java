package com.example.BackendArchitectureLab.DataAccess.Impl;

import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Entity.OperationalDeadLetterRecord;
import com.example.BackendArchitectureLab.Entity.OperationalIncident;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentAuditLog;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentDedup;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentSample;
import com.example.BackendArchitectureLab.Entity.OperationalNotificationAttempt;
import com.example.BackendArchitectureLab.Repository.OperationalDeadLetterRecordRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentAuditLogRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentDedupRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentSampleRepository;
import com.example.BackendArchitectureLab.Repository.OperationalNotificationAttemptRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OperationalIncidentDataAccessImpl implements IOperationalIncidentDataAccess {

    private static final int MAX_PAGE_SIZE = 100;

    private final OperationalIncidentRepository incidentRepository;
    private final OperationalIncidentDedupRepository dedupRepository;
    private final OperationalIncidentSampleRepository sampleRepository;
    private final OperationalNotificationAttemptRepository attemptRepository;
    private final OperationalDeadLetterRecordRepository deadLetterRepository;
    private final OperationalIncidentAuditLogRepository auditLogRepository;

    @Override
    public Optional<OperationalIncident> findIncidentById(UUID id) {
        return incidentRepository.findById(id);
    }

    @Override
    public Optional<OperationalIncident> findOpenByGroupKey(String groupKey) {
        return incidentRepository.findFirstByGroupKeyAndStatusOrderByRoundNumberDesc(groupKey, "OPEN");
    }

    @Override
    public Optional<OperationalIncident> findLatestByGroupKey(String groupKey) {
        return incidentRepository.findFirstByGroupKeyOrderByRoundNumberDesc(groupKey);
    }

    @Override
    public OperationalIncident saveIncident(OperationalIncident incident) {
        return incidentRepository.save(incident);
    }

    @Override
    public Page<OperationalIncident> searchIncidents(OperationalIncidentSearchQuery query) {
        OperationalIncidentSearchQuery effective = query == null ? new OperationalIncidentSearchQuery() : query;
        int page = Math.max(0, effective.getPage());
        int size = Math.max(1, Math.min(MAX_PAGE_SIZE, effective.getSize()));
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "lastOccurredAt"));
        Specification<OperationalIncident> spec = (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (StringUtils.hasText(effective.getStatus())) {
                predicates.add(cb.equal(root.get("status"), effective.getStatus().trim().toUpperCase(Locale.ROOT)));
            }
            if (effective.getAcknowledged() != null) {
                predicates.add(cb.equal(root.get("acknowledged"), effective.getAcknowledged()));
            }
            if (StringUtils.hasText(effective.getSourceService())) {
                predicates.add(cb.equal(root.get("sourceService"), effective.getSourceService().trim()));
            }
            if (StringUtils.hasText(effective.getIncidentType())) {
                predicates.add(cb.equal(root.get("incidentType"), effective.getIncidentType().trim()));
            }
            if (StringUtils.hasText(effective.getKeyword())) {
                String pattern = "%" + effective.getKeyword().trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("incidentCode")), pattern),
                        cb.like(cb.lower(root.get("errorCode")), pattern),
                        cb.like(cb.lower(root.get("faultScope")), pattern),
                        cb.like(cb.lower(root.get("latestSummary")), pattern)
                ));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return incidentRepository.findAll(spec, pageable);
    }

    @Override
    public Page<OperationalIncident> findIncidentsPage(Pageable pageable) {
        return incidentRepository.findAll(pageable);
    }

    @Override
    public List<OperationalIncident> findOpenWithPendingDigest(int limit) {
        return incidentRepository.findOpenWithPendingDigest(PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public Optional<OperationalIncidentDedup> findDedup(String sourceService, String sourceEventId) {
        return dedupRepository.findBySourceServiceAndSourceEventId(sourceService, sourceEventId);
    }

    @Override
    public OperationalIncidentDedup saveDedup(OperationalIncidentDedup dedup) {
        return dedupRepository.save(dedup);
    }

    @Override
    public long countSamples(UUID incidentId) {
        return sampleRepository.countByIncidentId(incidentId);
    }

    @Override
    public OperationalIncidentSample saveSample(OperationalIncidentSample sample) {
        return sampleRepository.save(sample);
    }

    @Override
    public List<OperationalIncidentSample> findSamples(UUID incidentId, int limit) {
        return sampleRepository.findByIncidentIdOrderByCapturedAtDesc(
                incidentId, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public boolean hasActiveNotificationAttempt(UUID incidentId) {
        return attemptRepository.hasActiveAttempt(incidentId);
    }

    @Override
    public OperationalNotificationAttempt saveNotificationAttempt(OperationalNotificationAttempt attempt) {
        return attemptRepository.save(attempt);
    }

    @Override
    public Optional<OperationalNotificationAttempt> findNotificationAttemptById(UUID id) {
        return attemptRepository.findById(id);
    }

    @Override
    public List<OperationalNotificationAttempt> findNotificationAttempts(UUID incidentId, int limit) {
        return attemptRepository.findByIncidentIdOrderByCreatedAtDesc(
                incidentId, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public List<OperationalNotificationAttempt> findDueNotificationAttempts(Date now, int limit) {
        return attemptRepository.findDueAttempts(now, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public Optional<OperationalDeadLetterRecord> findDeadLetterByDedupKey(String dedupKey) {
        return deadLetterRepository.findByDedupKey(dedupKey);
    }

    @Override
    public OperationalDeadLetterRecord saveDeadLetter(OperationalDeadLetterRecord record) {
        return deadLetterRepository.save(record);
    }

    @Override
    public List<OperationalDeadLetterRecord> findDeadLettersByIncidentId(UUID incidentId, int limit) {
        return deadLetterRepository.findByIncidentIdOrderByReceivedAtDesc(
                incidentId, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public long countDeadLetters() {
        return deadLetterRepository.count();
    }

    @Override
    public OperationalIncidentAuditLog saveAuditLog(OperationalIncidentAuditLog log) {
        return auditLogRepository.save(log);
    }

    @Override
    public List<OperationalIncidentAuditLog> findAuditLogs(UUID incidentId, int limit) {
        return auditLogRepository.findByIncidentIdOrderByCreatedAtDesc(
                incidentId, PageRequest.of(0, Math.max(1, limit)));
    }

    @Override
    public int purgeExpiredSamples(Date cutoff, int batchSize) {
        List<UUID> ids = sampleRepository.findExpiredIds(cutoff, PageRequest.of(0, Math.max(1, batchSize)));
        if (ids.isEmpty()) {
            return 0;
        }
        sampleRepository.deleteAllByIdInBatch(ids);
        return ids.size();
    }

    @Override
    public int purgeExpiredTerminalAttempts(Date cutoff, int batchSize) {
        List<UUID> ids = attemptRepository.findExpiredTerminalIds(cutoff, PageRequest.of(0, Math.max(1, batchSize)));
        if (ids.isEmpty()) {
            return 0;
        }
        attemptRepository.deleteAllByIdInBatch(ids);
        return ids.size();
    }

    @Override
    public int purgeExpiredDeadLetters(Date cutoff, int maxRecords, int batchSize) {
        int safeBatch = Math.max(1, batchSize);
        List<UUID> expiredIds = deadLetterRepository.findExpiredIds(cutoff, PageRequest.of(0, safeBatch));
        int deleted = 0;
        if (!expiredIds.isEmpty()) {
            deadLetterRepository.deleteAllByIdInBatch(expiredIds);
            deleted += expiredIds.size();
        }
        long remaining = deadLetterRepository.count();
        if (maxRecords > 0 && remaining > maxRecords) {
            int excess = (int) Math.min(safeBatch, remaining - maxRecords);
            List<UUID> oldestIds = deadLetterRepository.findOldestIds(PageRequest.of(0, excess));
            if (!oldestIds.isEmpty()) {
                deadLetterRepository.deleteAllByIdInBatch(oldestIds);
                deleted += oldestIds.size();
            }
        }
        return deleted;
    }

    @Override
    public int purgeExpiredResolvedIncidents(Date cutoff, int batchSize) {
        List<UUID> ids = incidentRepository.findExpiredResolvedIds(cutoff, PageRequest.of(0, Math.max(1, batchSize)))
                .getContent();
        if (ids.isEmpty()) {
            return 0;
        }
        sampleRepository.deleteByIncidentIdIn(ids);
        attemptRepository.deleteByIncidentIdIn(ids);
        auditLogRepository.deleteByIncidentIdIn(ids);
        dedupRepository.deleteByIncidentIdIn(ids);
        incidentRepository.deleteAllByIdInBatch(ids);
        return ids.size();
    }
}
