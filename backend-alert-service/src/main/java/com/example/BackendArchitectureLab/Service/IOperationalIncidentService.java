package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentDetailVo;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface IOperationalIncidentService {

    OperationalIncidentVo authenticateAndIngestReport(String rawToken, IncidentReportRequest request);

    OperationalIncidentVo ingestReport(String verifiedSourceService, IncidentReportRequest request);

    OperationalIncidentVo ingestLocalDeadLetter(
            String dltTopic,
            String originalTopic,
            int partitionNum,
            long recordOffset,
            String rawErrorCode,
            String rawHeadersSummary,
            byte[] rawPayload
    );

    PageResult<OperationalIncidentVo> searchIncidents(OperationalIncidentSearchQuery query);

    Flux<ServerSentEvent<List<OperationalIncidentVo>>> streamIncidents(int chunkSize);

    OperationalIncidentDetailVo getIncidentDetail(UUID id);

    OperationalIncidentVo acknowledgeIncident(UUID id, String operatorId, String note);

    OperationalIncidentVo resolveIncident(UUID id, String operatorId, String note);

    OperationalIncidentDetailVo.NotificationAttemptVo resendNotification(UUID id, String operatorId, String note);

    int scheduleDueDigests();

    int dispatchDueNotifications();

    PurgeSummary purgeExpiredRecords();

    record PurgeSummary(
            int purgedSamples,
            int purgedNotificationAttempts,
            int purgedDeadLetters,
            int purgedResolvedIncidents
    ) {
    }
}
