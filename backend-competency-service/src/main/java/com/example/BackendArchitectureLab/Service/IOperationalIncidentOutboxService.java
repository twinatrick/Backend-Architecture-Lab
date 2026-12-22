package com.example.BackendArchitectureLab.Service;

import java.util.Date;

/**
 * 來源服務本地維運事件待報 Outbox 服務介面。
 */
public interface IOperationalIncidentOutboxService {

    /**
     * 於呼叫端當前本地交易內寫入持久待報紀錄（依 sourceEventId 冪等）。
     */
    void enqueueInCurrentTransaction(
            String sourceEventId,
            String incidentType,
            String errorCode,
            String faultScope,
            String summary,
            String diagnosticSample,
            Date occurredAt);

    /**
     * 短交易領取待報紀錄並於交易外透過內部 HTTP 回報 alert-service。
     */
    int dispatchPendingOutbox();

    /**
     * 僅清理已成功回報且超過保留期之紀錄；未成功回報紀錄永久保留至成功或人工處理。
     */
    int purgeReportedOutbox();
}
