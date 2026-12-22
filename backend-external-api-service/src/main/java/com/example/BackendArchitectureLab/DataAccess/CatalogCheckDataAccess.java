package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Bo.CatalogCheckIssueSnapshot;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import com.example.BackendArchitectureLab.Entity.CatalogCheckBatch;
import com.example.BackendArchitectureLab.Entity.CatalogCheckIssue;
import com.example.BackendArchitectureLab.Repository.CatalogCheckBatchRepository;
import com.example.BackendArchitectureLab.Repository.CatalogCheckIssueRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class CatalogCheckDataAccess {
    static final int ISSUE_BATCH_SUBSET_SIZE = 50;

    private final CatalogCheckBatchRepository batches;
    private final CatalogCheckIssueRepository issues;

    public CatalogCheckBatch saveBatch(CatalogCheckBatch batch) {
        return batches.saveAndFlush(batch);
    }

    public void saveIssues(List<CatalogCheckIssue> details) {
        issues.saveAllAndFlush(details);
    }

    public Optional<CatalogCheckBatch> findOwned(UUID ownerId, UUID id) {
        return batches.findByIdAndOwnerId(id, ownerId);
    }

    public Page<CatalogCheckBatch> searchOwned(UUID ownerId, PriceType priceType, Status status, Pageable pageable) {
        return batches.searchOwned(ownerId, priceType, status, pageable);
    }

    public List<CatalogCheckBatch> findNextOwnedChunk(UUID ownerId, UUID cursor, int chunkSize) {
        return batches.findNextOwnedChunk(ownerId, cursor, PageRequest.of(0, chunkSize));
    }

    public List<CatalogCheckIssueSnapshot> findIssueSnapshots(UUID batchId) {
        return issues.findByBatchIdOrderByIssueOrderAsc(batchId);
    }

    public List<CatalogCheckIssueSnapshot> findIssueSnapshotsByBatchIds(List<UUID> batchIds) {
        if (batchIds == null || batchIds.isEmpty()) {
            return List.of();
        }
        List<CatalogCheckIssueSnapshot> results = new ArrayList<>();
        for (int start = 0; start < batchIds.size(); start += ISSUE_BATCH_SUBSET_SIZE) {
            int end = Math.min(start + ISSUE_BATCH_SUBSET_SIZE, batchIds.size());
            results.addAll(issues.findByBatchIdInOrderByBatchIdAscIssueOrderAsc(batchIds.subList(start, end)));
        }
        return results;
    }
}
