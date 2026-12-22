package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalIncident;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OperationalIncidentRepository
        extends JpaRepository<OperationalIncident, UUID>, JpaSpecificationExecutor<OperationalIncident> {

    Optional<OperationalIncident> findFirstByGroupKeyAndStatusOrderByRoundNumberDesc(String groupKey, String status);

    Optional<OperationalIncident> findFirstByGroupKeyOrderByRoundNumberDesc(String groupKey);

    @Query("""
            SELECT i FROM OperationalIncident i
            WHERE i.status = 'OPEN' AND i.unnotifiedCount > 0
            ORDER BY i.lastOccurredAt ASC
            """)
    List<OperationalIncident> findOpenWithPendingDigest(Pageable pageable);

    @Query("""
            SELECT i.id FROM OperationalIncident i
            WHERE i.status = 'RESOLVED' AND i.resolvedAt <= :cutoff
            ORDER BY i.resolvedAt ASC
            """)
    Page<UUID> findExpiredResolvedIds(@Param("cutoff") Date cutoff, Pageable pageable);
}
