package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiDto(description = "跨服務背景失敗內部回報載荷（來源身分由獨立回報憑證認定）")
public class IncidentReportRequest {

    @NotBlank(message = "來源事件識別碼不可為空")
    @Size(max = 160, message = "來源事件識別碼長度不可超過 160 字元")
    @ApiField(description = "來源端穩定去重事件識別鍵", example = "comp-dead:550e8400-e29b-41d4-a716-446655440000", required = true)
    private String sourceEventKey;

    @NotBlank(message = "事件種類不可為空")
    @Size(max = 64, message = "事件種類長度不可超過 64 字元")
    @ApiField(description = "穩定低基數事件種類", example = "COMPENSATION_EXHAUSTED", required = true)
    private String incidentType;

    @Size(max = 64, message = "錯誤代碼長度不可超過 64 字元")
    @ApiField(description = "穩定錯誤代碼（未提供或無法分類時歸入 UNKNOWN）", example = "MAX_RETRIES_EXCEEDED")
    private String errorCode;

    @NotBlank(message = "故障範圍不可為空")
    @Size(max = 120, message = "故障範圍長度不可超過 120 字元")
    @ApiField(description = "穩定故障範圍（如 topic 或外部供應商名稱，不含個別使用者或訊息 ID）", example = "compensation-events", required = true)
    private String faultScope;

    @NotBlank(message = "事件摘要不可為空")
    @Size(max = 500, message = "事件摘要長度不可超過 500 字元")
    @ApiField(description = "不含敏感資訊之精簡事件摘要", example = "補償事件重試已耗盡並轉入 DEAD 狀態", required = true)
    private String summary;

    @Size(max = 4096, message = "診斷樣本長度不可超過 4096 字元")
    @ApiField(description = "有限長度診斷樣本（寫入前將自動遮蔽機密並裁剪）", example = "eventType=PROJECT_MEMBER_SKILLS_REBIND retryCount=5")
    private String diagnosticSample;

    @ApiField(description = "來源失敗發生時間", format = "date-time", example = "2026-12-21T08:00:00Z")
    private Date occurredAt;
}
