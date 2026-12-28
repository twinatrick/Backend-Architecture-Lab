package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新職缺可編輯欄位；省略或 null 保留原值")
public class UpdateJobPostingRequest {

    @ApiField(description = "所屬公司唯一識別碼；省略或 null 不修改", example = "00000000-0000-0000-0000-000000000001", format = "uuid")
    private UUID companyId;

    @ApiField(description = "職缺標題；省略或 null 不修改", example = "資深後端工程師")
    private String title;

    @ApiField(description = "職缺來源網址；省略或 null 不修改", example = "https://example.com/jobs/1")
    private String url;

    @ApiField(description = "職缺詳細說明；省略或 null 不修改", example = "負責後端服務開發")
    private String description;

    @ApiField(description = "職位條件與要求；省略或 null 不修改", example = "熟悉 Java 與 Spring Boot")
    private String requirements;

    @ApiField(description = "職位工作職責；省略或 null 不修改", example = "維護服務與自動化測試")
    private String responsibilities;

    @ApiField(description = "薪資範圍；省略或 null 不修改", example = "80k - 100k")
    private String salaryRange;

    @ApiField(description = "發布日期；省略或 null 不修改", example = "2026-12-13")
    private LocalDate postedDate;

    @ApiField(description = "AI 分析紀錄；省略或 null 不修改", example = "技能需求包含 Java 與 SQL")
    private String geminiAnalysis;
}
