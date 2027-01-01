package com.example.BackendArchitectureLab.Domain;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;

public final class CatalogCheckTypes {
    private CatalogCheckTypes() {
    }

    @ApiDto(description = "目錄預檢價格種類")
    public enum PriceType {
        SELLING_PRICE,
        PURCHASE_COST
    }

    @ApiDto(description = "目錄預檢批次狀態")
    public enum Status {
        PASSED,
        REVIEW_REQUIRED,
        REJECTED
    }

    @ApiDto(description = "目錄預檢問題嚴重程度")
    public enum Severity {
        ERROR,
        WARNING,
        INFO
    }

    @ApiDto(description = "目錄預檢問題範圍")
    public enum Scope {
        ROW,
        BATCH
    }
}
