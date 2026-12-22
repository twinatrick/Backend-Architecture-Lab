package com.example.BackendArchitectureLab.Timer;

import com.example.BackendArchitectureLab.Service.IOperationalIncidentOutboxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 背景派送外部平台終態失敗至維運收件匣排程器。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "operational.incident.outbox-scheduler-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class OperationalIncidentOutboxScheduler {

    private final IOperationalIncidentOutboxService outboxService;

    @Scheduled(fixedDelayString = "${operational.incident.outbox-dispatch-delay-ms:15000}")
    public void dispatchOutbox() {
        try {
            outboxService.dispatchPendingOutbox();
        } catch (RuntimeException ex) {
            log.warn("派送維運事件 Outbox 時發生非預期錯誤", ex);
        }
    }

    @Scheduled(cron = "${operational.incident.outbox-purge-cron:0 35 3 * * *}")
    public void purgeReported() {
        try {
            outboxService.purgeReportedOutbox();
        } catch (RuntimeException ex) {
            log.warn("清理已回報維運事件 Outbox 時發生非預期錯誤", ex);
        }
    }
}
