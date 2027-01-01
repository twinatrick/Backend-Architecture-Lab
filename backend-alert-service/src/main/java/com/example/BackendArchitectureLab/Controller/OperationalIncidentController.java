package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.OperationalIncidentActionRequest;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentDetailVo;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/incidents")
@RequiredArgsConstructor
@RequirePermission(layer = "OperationalIncident")
@ApiControllerTag(name = "維運事件收件匣", description = "查詢維運事件摘要、確認知悉、人工結案與通知重送管理")
public class OperationalIncidentController {

    private final IOperationalIncidentService operationalIncidentService;

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "分頁查詢維運事件", description = "依狀態、知悉狀態、來源服務與錯誤代碼查詢維運事件摘要")
    public ResponseType<PageResult<OperationalIncidentVo>> searchIncidents(
            @ApiBody OperationalIncidentSearchQuery query) {
        return ResponseType.Success(operationalIncidentService.searchIncidents(query));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationAuth(summary = "串流查詢維運事件清單", description = "以分塊 SSE 串流讀取維運事件摘要")
    public Flux<ServerSentEvent<List<OperationalIncidentVo>>> streamIncidents(
            @ApiQuery(description = "每批次筆數", defaultValue = "250", required = false) int chunkSize) {
        return operationalIncidentService.streamIncidents(chunkSize);
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "取得維運事件詳情", description = "包含有限診斷樣本、通知嘗試紀錄、本地死信紀錄與管理稽核紀錄")
    public ResponseType<OperationalIncidentDetailVo> getIncidentDetail(
            @ApiPath(description = "維運事件 ID", format = "uuid", example = "00000000-0000-0000-0000-000000000001") UUID id) {
        return ResponseType.Success(operationalIncidentService.getIncidentDetail(id));
    }

    @PostMapping("/{id}/acknowledge")
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "確認知悉維運事件", description = "記錄管理者已知悉並降低後續摘要頻率，不代表問題已修復或結案")
    public ResponseType<OperationalIncidentVo> acknowledgeIncident(
            @ApiPath(description = "維運事件 ID", format = "uuid", example = "00000000-0000-0000-0000-000000000001") UUID id,
            @ApiBody OperationalIncidentActionRequest request) {
        return ResponseType.Success(
                operationalIncidentService.acknowledgeIncident(id, null, request.getNote())
        );
    }

    @PostMapping("/{id}/resolve")
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "人工結案維運事件", description = "將事件標記為 RESOLVED，不反向變更來源服務業務資料狀態")
    public ResponseType<OperationalIncidentVo> resolveIncident(
            @ApiPath(description = "維運事件 ID", format = "uuid", example = "00000000-0000-0000-0000-000000000001") UUID id,
            @ApiBody OperationalIncidentActionRequest request) {
        return ResponseType.Success(
                operationalIncidentService.resolveIncident(id, null, request.getNote())
        );
    }

    @PostMapping("/{id}/notifications/resend")
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "重送維運事件外部通知", description = "手動建立一筆新的外部通知嘗試（非業務資料重放）")
    public ResponseType<OperationalIncidentDetailVo.NotificationAttemptVo> resendNotification(
            @ApiPath(description = "維運事件 ID", format = "uuid", example = "00000000-0000-0000-0000-000000000001") UUID id,
            @ApiBody OperationalIncidentActionRequest request) {
        return ResponseType.Success(
                operationalIncidentService.resendNotification(id, null, request.getNote())
        );
    }
}
