package com.example.BackendArchitectureLab.DataAccess.Impl;

import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentOutboxDataAccess;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentOutboxRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 維運事件待報 Outbox DataAccess 實作。
 */
@Repository
@RequiredArgsConstructor
public class OperationalIncidentOutboxDataAccessImpl implements IOperationalIncidentOutboxDataAccess {

    private final OperationalIncidentOutboxRepository repository;

    @Override
    public Optional<OperationalIncidentOutbox> findById(UUID id) {
        return repository.findById(id);
    }

    @Override
    public Optional<OperationalIncidentOutbox> findBySourceEventId(String sourceEventId) {
        return repository.findBySourceEventId(sourceEventId);
    }

    @Override
    public OperationalIncidentOutbox save(OperationalIncidentOutbox entity) {
        return repository.save(entity);
    }

    @Override
    public List<OperationalIncidentOutbox> findClaimable(Date now, Pageable pageable) {
        return repository.findClaimable(now, pageable);
    }

    @Override
    public int purgeReportedBefore(Date cutoff, int batchSize) {
        List<UUID> ids = repository.findExpiredReportedIds(
                cutoff, PageRequest.of(0, Math.max(1, batchSize)));
        if (ids.isEmpty()) {
            return 0;
        }
        return repository.deleteReportedByIdIn(ids);
    }
}
