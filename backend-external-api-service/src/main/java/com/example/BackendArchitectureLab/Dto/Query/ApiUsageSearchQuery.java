package com.example.BackendArchitectureLab.Dto.Query;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * API 用量紀錄分頁搜尋查詢參數。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ApiDto(description = "API 用量紀錄分頁搜尋查詢參數")
public class ApiUsageSearchQuery extends BaseSearchQuery {

    @ApiField(description = "查詢起始時間（選填，預設近 30 天）", example = "2026-12-01T00:00:00Z")
    private Date start;

    @ApiField(description = "查詢結束時間（選填，預設當前時間）", example = "2026-12-31T23:59:59Z")
    private Date end;

    @ApiField(description = "服務名稱篩選（如 WHISPER、TTS、OPENAI）", example = "WHISPER")
    private String service;

    @ApiField(description = "呼叫類型篩選", example = "TRANSCRIBE")
    private String callType;

    @ApiField(description = "使用者 ID 篩選", format = "uuid", example = "00000000-0000-0000-0000-000000000001")
    private String userId;
}
