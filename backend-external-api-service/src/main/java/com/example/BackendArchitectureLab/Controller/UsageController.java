package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Service.IApiUsageLogService;
import com.example.BackendArchitectureLab.Vo.ApiUsageLogVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageSummaryVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.Date;
import java.util.List;

@RestController
@RequestMapping("/external/usage")
@ApiControllerTag(name = "API Usage", description = "API 使用記錄與成本管理查詢相關 API")
@RequiredArgsConstructor
@RequirePermission(layer = "ApiUsage")
public class UsageController {

    private final IApiUsageLogService apiUsageLogService;

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "分頁搜尋 API 使用記錄", description = "依時間區間與服務條件分頁查詢 API 使用記錄。")
    public ResponseType<PageResult<ApiUsageLogVo>> searchUsageLogs(
            @ApiBody(description = "API 使用記錄分頁搜尋條件") ApiUsageSearchQuery query) {
        return new ResponseType<>(apiUsageLogService.searchUsageLogs(query));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationAuth(summary = "串流取得 API 使用記錄 (SSE)", description = "以 Server-Sent Events 分區塊串流取得 API 使用記錄。")
    public Flux<ServerSentEvent<List<ApiUsageLogVo>>> streamUsageLogs(
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "單一串流區塊筆數", example = "250") int chunkSize) {
        return apiUsageLogService.streamUsageLogsChunked(chunkSize);
    }

    @GetMapping("/summary")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "取得使用摘要", description = "依時間區間取得資料庫聚合之 API 使用統計摘要，可依服務篩選。")
    public ResponseType<ApiUsageSummaryVo> getSummary(
            @ApiQuery(name = "start", required = true, description = "統計起始時間（ISO 8601 格式）", example = "2026-04-01T00:00:00Z")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date start,
            @ApiQuery(name = "end", required = true, description = "統計結束時間（ISO 8601 格式）", example = "2026-04-30T23:59:59Z")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date end,
            @ApiQuery(name = "service", required = false, description = "篩選之外部服務名稱", example = "OPENAI") String service) {
        return new ResponseType<>(apiUsageLogService.getSummary(start, end, service));
    }
}
