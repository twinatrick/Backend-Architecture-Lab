package com.example.BackendArchitectureLab.Vo;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@ApiDto(description = "本次規則的乾跑結果，不代表正式匯入安全，不包含擁有者或完整 CSV")
public class CatalogCheckReportVo {
    @ApiField(description = "批次識別碼", format = "uuid", example = "00000000-0000-0000-0000-000000000001")
    private UUID id;

    @ApiField(description = "預檢狀態", example = "REVIEW_REQUIRED")
    private Status status;

    @ApiField(description = "報告建立時間", example = "2026-12-20T13:00:00Z")
    private Date createdAt;

    @ApiField(description = "兩份清單共同宣告的價格種類", example = "SELLING_PRICE")
    private PriceType priceType;

    @ApiField(description = "執行時保存的規則版本", example = "1.0.0")
    private String ruleVersion;

    @ApiField(description = "絕對變動比例門檻，0.20 表示百分之二十", example = "0.20")
    private BigDecimal warningThreshold;

    @ApiField(description = "待匯入資料記錄總數", example = "2")
    private int totalRows;

    @ApiField(description = "沒有 ERROR 的待匯入列數", example = "2")
    private int validRows;

    @ApiField(description = "ERROR 問題數，不是錯誤列數", example = "0")
    private int errorCount;

    @ApiField(description = "WARNING 問題數，包含批次問題", example = "1")
    private int warningCount;

    @ApiField(description = "INFO 問題數", example = "1")
    private int infoCount;

    @ApiField(description = "全部問題，最多 1501 項，不截斷", example = "[]")
    private List<CatalogCheckIssueVo> issues;
}
