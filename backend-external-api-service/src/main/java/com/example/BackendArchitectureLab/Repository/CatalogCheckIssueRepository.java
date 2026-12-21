package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Bo.CatalogCheckIssueSnapshot;
import com.example.BackendArchitectureLab.Entity.CatalogCheckIssue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CatalogCheckIssueRepository extends JpaRepository<CatalogCheckIssue, UUID> {
    List<CatalogCheckIssueSnapshot> findByBatchIdOrderByIssueOrderAsc(UUID batchId);

    List<CatalogCheckIssueSnapshot> findByBatchIdInOrderByBatchIdAscIssueOrderAsc(Collection<UUID> batchIds);
}
