package com.example.BackendArchitectureLab.Entity;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "catalog_check_batch")
@Getter
@Setter
public class CatalogCheckBatch extends BaseEntity {
    @Column(nullable = false, updatable = false)
    private UUID ownerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24, updatable = false)
    private Status status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24, updatable = false)
    private PriceType priceType;

    @Column(nullable = false, length = 32, updatable = false)
    private String ruleVersion;

    @Column(nullable = false, precision = 3, scale = 2, updatable = false)
    private BigDecimal warningThreshold;

    @Column(nullable = false, updatable = false)
    private int totalRows;

    @Column(nullable = false, updatable = false)
    private int validRows;

    @Column(nullable = false, updatable = false)
    private int errorCount;

    @Column(nullable = false, updatable = false)
    private int warningCount;

    @Column(nullable = false, updatable = false)
    private int infoCount;
}
