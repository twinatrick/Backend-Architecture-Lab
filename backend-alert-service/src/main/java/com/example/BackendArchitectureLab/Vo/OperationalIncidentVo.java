package com.example.BackendArchitectureLab.Vo;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiDto(description = "維運事件摘要檢視物件")
public class OperationalIncidentVo {

    @ApiField(description = "維運事件唯一識別碼", format = "uuid", example = "123e4567-e89b-12d3-a456-426614174000")
    private UUID id;

    @ApiField(description = "穩定事件編號", example = "INC-A1B2C3D4-R1")
    private String incidentCode;

    @ApiField(description = "聚合群組鍵", example = "alert-service|KAFKA_DLT|DESERIALIZATION_ERROR|socketSend")
    private String groupKey;

    @ApiField(description = "事件輪次", example = "1")
    private int roundNumber;

    @ApiField(description = "來源服務", example = "alert-service")
    private String sourceService;

    @ApiField(description = "事件種類", example = "KAFKA_DLT")
    private String incidentType;

    @ApiField(description = "穩定錯誤代碼", example = "DESERIALIZATION_ERROR")
    private String errorCode;

    @ApiField(description = "故障範圍", example = "socketSend")
    private String faultScope;

    @ApiField(description = "狀態（OPEN / RESOLVED）", example = "OPEN")
    private String status;

    @ApiField(description = "是否已確認知悉", example = "false")
    private boolean acknowledged;

    @ApiField(description = "確認知悉操作者", example = "admin")
    private String acknowledgedBy;

    @ApiField(description = "確認知悉時間")
    private Date acknowledgedAt;

    @ApiField(description = "人工結案操作者", example = "admin")
    private String resolvedBy;

    @ApiField(description = "人工結案時間")
    private Date resolvedAt;

    @ApiField(description = "本輪累計發生次數", example = "3")
    private long occurrenceCount;

    @ApiField(description = "尚未通知之新增次數", example = "0")
    private long unnotifiedCount;

    @ApiField(description = "首次發生時間")
    private Date firstOccurredAt;

    @ApiField(description = "最近發生時間")
    private Date lastOccurredAt;

    @ApiField(description = "最近通知排程時間")
    private Date lastNotifiedAt;

    @ApiField(description = "事件摘要說明", example = "socketSend 訊息隔離至死信佇列")
    private String latestSummary;

    @ApiField(description = "外部 Discord 主動通知是否已啟用", example = "false")
    private boolean discordNotificationEnabled;
}
