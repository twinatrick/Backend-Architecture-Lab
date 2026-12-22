package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 維運事件待報 Outbox 資料存取介面。
 */
@Repository
public interface OperationalIncidentOutboxRepository
        extends JpaRepository<OperationalIncidentOutbox, UUID> {

    Optional<OperationalIncidentOutbox> findBySourceEventId(String sourceEventId);

    @Query("SELECT o FROM OperationalIncidentOutbox o "
            + "WHERE ((o.status IN ('PENDING', 'FAILED') AND o.nextAttemptAt <= :now) "
            + "OR (o.status = 'REPORTING' AND o.leaseExpiresAt IS NOT NULL AND o.leaseExpiresAt <= :now)) "
            + "ORDER BY o.nextAttemptAt ASC")
    List<OperationalIncidentOutbox> findClaimable(@Param("now") Date now, Pageable pageable);

    @Query("SELECT o.id FROM OperationalIncidentOutbox o "
            + "WHERE o.status = 'REPORTED' AND o.reportedAt < :cutoff ORDER BY o.reportedAt ASC")
    List<UUID> findExpiredReportedIds(@Param("cutoff") Date cutoff, Pageable pageable);

    @Modifying
    @Query("DELETE FROM OperationalIncidentOutbox o WHERE o.id IN :ids AND o.status = 'REPORTED'")
    int deleteReportedByIdIn(@Param("ids") List<UUID> ids);
}
