package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Vo.ApiUsageLogVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageSummaryVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.Date;
import java.util.List;

public interface IApiUsageLogService {

    PageResult<ApiUsageLogVo> searchUsageLogs(ApiUsageSearchQuery query);

    Flux<ServerSentEvent<List<ApiUsageLogVo>>> streamUsageLogsChunked(int chunkSize);

    ApiUsageSummaryVo getSummary(Date start, Date end, String service);
}
