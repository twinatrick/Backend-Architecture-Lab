package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import com.example.BackendArchitectureLab.Entity.CatalogCheckBatch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CatalogCheckBatchRepository extends JpaRepository<CatalogCheckBatch, UUID> {
    Optional<CatalogCheckBatch> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Query("""
            SELECT b FROM CatalogCheckBatch b
            WHERE b.ownerId = :ownerId
              AND (:priceType IS NULL OR b.priceType = :priceType)
              AND (:status IS NULL OR b.status = :status)
            """)
    Page<CatalogCheckBatch> searchOwned(
            @Param("ownerId") UUID ownerId,
            @Param("priceType") PriceType priceType,
            @Param("status") Status status,
            Pageable pageable);

    @Query("""
            SELECT b FROM CatalogCheckBatch b
            WHERE b.ownerId = :ownerId
              AND (:cursor IS NULL OR b.id > :cursor)
            ORDER BY b.id ASC
            """)
    List<CatalogCheckBatch> findNextOwnedChunk(
            @Param("ownerId") UUID ownerId,
            @Param("cursor") UUID cursor,
            Pageable pageable);
}
