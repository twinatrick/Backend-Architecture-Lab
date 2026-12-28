package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import org.springframework.data.domain.Pageable;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 維運事件待報 Outbox DataAccess 介面。
 */
public interface IOperationalIncidentOutboxDataAccess {

    Optional<OperationalIncidentOutbox> findById(UUID id);

    Optional<OperationalIncidentOutbox> findBySourceEventId(String sourceEventId);

    OperationalIncidentOutbox save(OperationalIncidentOutbox entity);

    List<OperationalIncidentOutbox> findClaimable(Date now, Pageable pageable);

    int purgeReportedBefore(Date cutoff, int batchSize);
}
