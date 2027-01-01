package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalIncidentDedup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OperationalIncidentDedupRepository extends JpaRepository<OperationalIncidentDedup, UUID> {

    Optional<OperationalIncidentDedup> findBySourceServiceAndSourceEventId(String sourceService, String sourceEventId);

    @Modifying
    @Query("DELETE FROM OperationalIncidentDedup d WHERE d.incidentId IN :incidentIds")
    int deleteByIncidentIdIn(@Param("incidentIds") Collection<UUID> incidentIds);
}
