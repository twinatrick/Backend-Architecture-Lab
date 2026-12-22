package com.example.BackendArchitectureLab.Vo;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Scope;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Severity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@ApiDto(description = "有界預檢問題；批次問題的列號與 SKU 為空")
public class CatalogCheckIssueVo {
    @ApiField(description = "問題範圍 ROW 或 BATCH", example = "ROW")
    private Scope scope;

    @ApiField(description = "不含標頭、從一開始的資料記錄序號；批次問題為空", example = "1")
    private Integer rowNumber;

    @ApiField(description = "通過驗證的 SKU；無效或批次問題為空", example = "DEMO-001")
    private String sku;

    @ApiField(description = "固定問題代碼", example = "PRICE_CHANGE_WARNING")
    private String code;

    @ApiField(description = "嚴重程度 ERROR、WARNING 或 INFO", example = "WARNING")
    private Severity severity;

    @ApiField(description = "固定安全說明，不含原始欄位", example = "價格絕對變動比例達百分之二十，請人工確認")
    private String message;

    @ApiField(description = "僅價格變動問題提供基準價格", example = "100.00")
    private BigDecimal baselinePrice;

    @ApiField(description = "僅價格變動問題提供待匯入價格", example = "120.00")
    private BigDecimal candidatePrice;
}
