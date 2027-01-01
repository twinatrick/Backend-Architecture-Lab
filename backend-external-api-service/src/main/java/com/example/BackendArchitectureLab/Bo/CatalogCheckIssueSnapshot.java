package com.example.BackendArchitectureLab.Bo;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Scope;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Severity;

import java.math.BigDecimal;
import java.util.UUID;

public record CatalogCheckIssueSnapshot(
        UUID batchId,
        Scope scope,
        Integer rowNumber,
        String sku,
        String code,
        Severity severity,
        String message,
        BigDecimal baselinePrice,
        BigDecimal candidatePrice
) {
}
