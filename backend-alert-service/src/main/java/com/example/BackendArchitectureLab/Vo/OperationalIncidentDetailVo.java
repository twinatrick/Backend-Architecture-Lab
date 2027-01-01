package com.example.BackendArchitectureLab.Vo;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ApiDto(description = "維運事件完整明細檢視物件")
public class OperationalIncidentDetailVo {

    @ApiField(description = "事件摘要")
    private OperationalIncidentVo incident;

    @ApiField(description = "有界遮蔽診斷樣本清單")
    private List<SampleItemVo> samples;

    @ApiField(description = "外部通知嘗試紀錄清單")
    private List<NotificationAttemptVo> notificationAttempts;

    @ApiField(description = "關聯本地死信紀錄摘要清單")
    private List<DeadLetterSummaryVo> deadLetterRecords;

    @ApiField(description = "管理操作稽核紀錄清單")
    private List<AuditLogVo> auditLogs;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @ApiDto(description = "維運事件遮蔽診斷樣本")
    public static class SampleItemVo {
        @ApiField(description = "樣本 ID", format = "uuid", example = "123e4567-e89b-12d3-a456-426614174001")
        private UUID id;
        @ApiField(description = "來源事件去重識別鍵", example = "socketSend.DLT:0:12")
        private String sourceEventKey;
        @ApiField(description = "已遮蔽機密之有限診斷內容")
        private String sanitizedSample;
        @ApiField(description = "擷取時間")
        private Date capturedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @ApiDto(description = "維運事件通知嘗試紀錄")
    public static class NotificationAttemptVo {
        @ApiField(description = "通知嘗試 ID", format = "uuid", example = "123e4567-e89b-12d3-a456-426614174002")
        private UUID id;
        @ApiField(description = "通知管道", example = "DISCORD")
        private String channel;
        @ApiField(description = "觸發原因", example = "INITIAL")
        private String triggerType;
        @ApiField(description = "投遞狀態", example = "SENT")
        private String status;
        @ApiField(description = "已嘗試次數", example = "1")
        private int attemptCount;
        @ApiField(description = "下次預計嘗試時間")
        private Date nextAttemptAt;
        @ApiField(description = "最近 HTTP 狀態碼", example = "204")
        private Integer lastHttpStatus;
        @ApiField(description = "最近錯誤摘要")
        private String lastError;
        @ApiField(description = "建立時間")
        private Date createdAt;
        @ApiField(description = "最後更新時間")
        private Date updatedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @ApiDto(description = "本地死信紀錄摘要")
    public static class DeadLetterSummaryVo {
        @ApiField(description = "死信紀錄 ID", format = "uuid", example = "123e4567-e89b-12d3-a456-426614174003")
        private UUID id;
        @ApiField(description = "死信佇列名稱", example = "socketSend.DLT")
        private String dltTopic;
        @ApiField(description = "原始佇列名稱", example = "socketSend")
        private String originalTopic;
        @ApiField(description = "分割區編號", example = "0")
        private int partitionNum;
        @ApiField(description = "訊息位移量", example = "12")
        private long recordOffset;
        @ApiField(description = "穩定錯誤代碼", example = "DESERIALIZATION_ERROR")
        private String errorCode;
        @ApiField(description = "內容是否因大小上限截斷", example = "false")
        private boolean payloadTruncated;
        @ApiField(description = "原始位元組大小", example = "128")
        private int payloadSizeBytes;
        @ApiField(description = "收件時間")
        private Date receivedAt;
    }

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @ApiDto(description = "維運管理稽核紀錄")
    public static class AuditLogVo {
        @ApiField(description = "稽核 ID", format = "uuid", example = "123e4567-e89b-12d3-a456-426614174004")
        private UUID id;
        @ApiField(description = "操作動作", example = "ACKNOWLEDGE")
        private String action;
        @ApiField(description = "操作者帳號", example = "admin")
        private String operatorName;
        @ApiField(description = "操作備註")
        private String note;
        @ApiField(description = "操作時間")
        private Date createdAt;
    }
}
