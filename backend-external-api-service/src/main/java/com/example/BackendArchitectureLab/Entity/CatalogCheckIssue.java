package com.example.BackendArchitectureLab.Entity;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Scope;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Severity;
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
@Table(name = "catalog_check_issue")
@Getter
@Setter
public class CatalogCheckIssue extends BaseEntity {
    @Column(nullable = false, updatable = false)
    private UUID batchId;

    @Column(nullable = false, updatable = false)
    private int issueOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8, updatable = false)
    private Scope scope;

    @Column(updatable = false)
    private Integer rowNumber;

    @Column(length = 64, updatable = false)
    private String sku;

    @Column(nullable = false, length = 40, updatable = false)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8, updatable = false)
    private Severity severity;

    @Column(nullable = false, length = 160, updatable = false)
    private String message;

    @Column(precision = 10, scale = 2, updatable = false)
    private BigDecimal baselinePrice;

    @Column(precision = 10, scale = 2, updatable = false)
    private BigDecimal candidatePrice;
}
