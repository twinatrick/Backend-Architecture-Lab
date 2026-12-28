package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Entity.OperationalDeadLetterRecord;
import com.example.BackendArchitectureLab.Entity.OperationalIncident;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentAuditLog;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentDedup;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentSample;
import com.example.BackendArchitectureLab.Entity.OperationalNotificationAttempt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IOperationalIncidentDataAccess {

    Optional<OperationalIncident> findIncidentById(UUID id);

    Optional<OperationalIncident> findOpenByGroupKey(String groupKey);

    Optional<OperationalIncident> findLatestByGroupKey(String groupKey);

    OperationalIncident saveIncident(OperationalIncident incident);

    Page<OperationalIncident> searchIncidents(OperationalIncidentSearchQuery query);

    Page<OperationalIncident> findIncidentsPage(Pageable pageable);

    List<OperationalIncident> findOpenWithPendingDigest(int limit);

    Optional<OperationalIncidentDedup> findDedup(String sourceService, String sourceEventId);

    OperationalIncidentDedup saveDedup(OperationalIncidentDedup dedup);

    long countSamples(UUID incidentId);

    OperationalIncidentSample saveSample(OperationalIncidentSample sample);

    List<OperationalIncidentSample> findSamples(UUID incidentId, int limit);

    boolean hasActiveNotificationAttempt(UUID incidentId);

    OperationalNotificationAttempt saveNotificationAttempt(OperationalNotificationAttempt attempt);

    Optional<OperationalNotificationAttempt> findNotificationAttemptById(UUID id);

    List<OperationalNotificationAttempt> findNotificationAttempts(UUID incidentId, int limit);

    List<OperationalNotificationAttempt> findDueNotificationAttempts(Date now, int limit);

    Optional<OperationalDeadLetterRecord> findDeadLetterByDedupKey(String dedupKey);

    OperationalDeadLetterRecord saveDeadLetter(OperationalDeadLetterRecord record);

    List<OperationalDeadLetterRecord> findDeadLettersByIncidentId(UUID incidentId, int limit);

    long countDeadLetters();

    OperationalIncidentAuditLog saveAuditLog(OperationalIncidentAuditLog log);

    List<OperationalIncidentAuditLog> findAuditLogs(UUID incidentId, int limit);

    int purgeExpiredSamples(Date cutoff, int batchSize);

    int purgeExpiredTerminalAttempts(Date cutoff, int batchSize);

    int purgeExpiredDeadLetters(Date cutoff, int maxRecords, int batchSize);

    int purgeExpiredResolvedIncidents(Date cutoff, int batchSize);
}
