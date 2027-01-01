package com.example.BackendArchitectureLab.Timer;

import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OperationalIncidentScheduler {

    private final IOperationalIncidentService operationalIncidentService;

    @Scheduled(fixedDelayString = "${operational.incident.dispatch-interval-ms:15000}")
    public void dispatchDueIncidentNotifications() {
        try {
            operationalIncidentService.dispatchDueNotifications();
        } catch (Exception exception) {
            log.warn("維運事件外部通知背景派送發生未預期錯誤: {}", exception.getMessage());
        }
    }

    @Scheduled(cron = "${operational.incident.retention.cleanup-cron:0 15 3 * * *}")
    public void purgeExpiredOperationalRecords() {
        try {
            operationalIncidentService.purgeExpiredRecords();
        } catch (Exception exception) {
            log.warn("維運事件保留期背景清理發生未預期錯誤: {}", exception.getMessage());
        }
    }
}
