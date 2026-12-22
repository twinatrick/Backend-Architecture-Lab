package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalIncidentAuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface OperationalIncidentAuditLogRepository extends JpaRepository<OperationalIncidentAuditLog, UUID> {

    List<OperationalIncidentAuditLog> findByIncidentIdOrderByCreatedAtDesc(UUID incidentId, Pageable pageable);

    @Modifying
    @Query("DELETE FROM OperationalIncidentAuditLog l WHERE l.incidentId IN :incidentIds")
    int deleteByIncidentIdIn(@Param("incidentIds") Collection<UUID> incidentIds);
}
