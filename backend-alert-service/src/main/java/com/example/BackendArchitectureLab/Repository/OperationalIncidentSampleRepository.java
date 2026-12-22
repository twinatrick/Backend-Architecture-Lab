package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalIncidentSample;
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
public interface OperationalIncidentSampleRepository extends JpaRepository<OperationalIncidentSample, UUID> {

    long countByIncidentId(UUID incidentId);

    List<OperationalIncidentSample> findByIncidentIdOrderByCapturedAtDesc(UUID incidentId, Pageable pageable);

    @Query("""
            SELECT s.id FROM OperationalIncidentSample s
            WHERE s.capturedAt <= :cutoff
            ORDER BY s.capturedAt ASC
            """)
    List<UUID> findExpiredIds(@Param("cutoff") Date cutoff, Pageable pageable);

    @Modifying
    @Query("DELETE FROM OperationalIncidentSample s WHERE s.incidentId IN :incidentIds")
    int deleteByIncidentIdIn(@Param("incidentIds") Collection<UUID> incidentIds);
}
