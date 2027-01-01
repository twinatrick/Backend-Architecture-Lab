package com.example.BackendArchitectureLab.Dto.Query;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 語音日記分頁搜尋查詢參數。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
@ApiDto(description = "語音日記分頁搜尋查詢參數")
public class VoiceDiarySearchQuery extends BaseSearchQuery {

    @ApiField(description = "選填使用者 ID（若提供則必須與當前登入者相同，否則拒絕存取）", format = "uuid", example = "00000000-0000-0000-0000-000000000001")
    private String userId;

    @ApiField(description = "關鍵字（模糊搜尋逐字稿 transcript）", example = "會議紀錄")
    private String keyword;

    @ApiField(description = "語言篩選", example = "zh")
    private String language;

    @ApiField(description = "來源平台篩選（如 DISCORD、LINE）", example = "LINE")
    private String source;

    @ApiField(description = "查詢起始時間（ISO 8601 格式）", example = "2026-04-01T00:00:00Z")
    private Date start;

    @ApiField(description = "查詢結束時間（ISO 8601 格式）", example = "2026-04-30T23:59:59Z")
    private Date end;
}
