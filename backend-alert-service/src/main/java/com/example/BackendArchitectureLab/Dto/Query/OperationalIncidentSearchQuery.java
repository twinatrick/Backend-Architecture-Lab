package com.example.BackendArchitectureLab.Dto.Query;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "維運事件收件匣分頁查詢條件")
public class OperationalIncidentSearchQuery extends BaseSearchQuery {

    @ApiField(description = "事件狀態篩選（OPEN / RESOLVED）", example = "OPEN")
    private String status;

    @ApiField(description = "確認知悉狀態篩選", example = "false")
    private Boolean acknowledged;

    @ApiField(description = "來源服務篩選", example = "competency-service")
    private String sourceService;

    @ApiField(description = "事件種類篩選", example = "COMPENSATION_DEAD")
    private String incidentType;

    @ApiField(description = "關鍵字模糊搜尋（事件編號／錯誤代碼／摘要）", example = "COMPENSATION")
    private String keyword;
}
