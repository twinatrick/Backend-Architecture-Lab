package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalNotificationAttempt;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public interface OperationalNotificationAttemptRepository extends JpaRepository<OperationalNotificationAttempt, UUID> {

    List<OperationalNotificationAttempt> findByIncidentIdOrderByCreatedAtDesc(UUID incidentId, Pageable pageable);

    @Query("""
            SELECT a FROM OperationalNotificationAttempt a
            WHERE a.status IN ('PENDING', 'RETRY_SCHEDULED') AND a.nextAttemptAt <= :now
            ORDER BY a.nextAttemptAt ASC, a.createdAt ASC
            """)
    List<OperationalNotificationAttempt> findDueAttempts(@Param("now") Date now, Pageable pageable);

    @Query("""
            SELECT COUNT(a) > 0 FROM OperationalNotificationAttempt a
            WHERE a.incidentId = :incidentId AND a.status IN ('PENDING', 'RETRY_SCHEDULED')
            """)
    boolean hasActiveAttempt(@Param("incidentId") UUID incidentId);

    @Query("""
            SELECT a.id FROM OperationalNotificationAttempt a
            WHERE a.status IN ('SENT', 'SKIPPED_DISABLED', 'PERMANENT_FAILED', 'EXHAUSTED')
              AND a.updatedAt <= :cutoff
            ORDER BY a.updatedAt ASC
            """)
    List<UUID> findExpiredTerminalIds(@Param("cutoff") Date cutoff, Pageable pageable);

    @Modifying
    @Query("DELETE FROM OperationalNotificationAttempt a WHERE a.incidentId IN :incidentIds")
    int deleteByIncidentIdIn(@Param("incidentIds") Collection<UUID> incidentIds);
}
