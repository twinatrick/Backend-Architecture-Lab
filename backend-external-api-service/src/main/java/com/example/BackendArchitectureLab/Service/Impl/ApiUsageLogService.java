package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IApiUsageLogDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import com.example.BackendArchitectureLab.Mapper.ApiUsageLogMapper;
import com.example.BackendArchitectureLab.Service.IApiUsageLogService;
import com.example.BackendArchitectureLab.Util.ChunkedSseStreamHelper;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.ApiUsageLogVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageSummaryVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ApiUsageLogService implements IApiUsageLogService {

    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "service", "callType", "inputUnit", "inputAmount", "estimatedCost", "userId",
            "createdTime", "updatedTime"
    );

    private final IApiUsageLogDataAccess apiUsageLogDataAccess;
    private final ApiUsageLogMapper apiUsageLogMapper;
    private final TransactionExecutor transactionExecutor;

    @Override
    public PageResult<ApiUsageLogVo> searchUsageLogs(ApiUsageSearchQuery query) {
        ApiUsageSearchQuery effectiveQuery = query != null ? query : new ApiUsageSearchQuery();
        if (effectiveQuery.getStart() != null && effectiveQuery.getEnd() != null
                && effectiveQuery.getStart().after(effectiveQuery.getEnd())) {
            throw new IllegalArgumentException("查詢起始時間不可晚於結束時間");
        }
        return transactionExecutor.executeReadOnly(() -> {
            SEARCH_SORT_POLICY.validate(effectiveQuery.getSortBy(), effectiveQuery.getSortDir());
            Page<ApiUsageLog> page = apiUsageLogDataAccess.search(effectiveQuery);
            List<ApiUsageLogVo> vos = page.getContent().stream()
                    .map(apiUsageLogMapper::toVo)
                    .toList();
            return PageResult.of(page, vos);
        });
    }

    @Override
    public Flux<ServerSentEvent<List<ApiUsageLogVo>>> streamUsageLogsChunked(int chunkSize) {
        return ChunkedSseStreamHelper.stream(
                "api usage logs",
                chunkSize,
                (page, size) -> transactionExecutor.executeReadOnly(() -> {
                    PageRequest pageRequest = PageRequest.of(
                            page,
                            size,
                            Sort.by(Sort.Direction.DESC, "createdTime")
                    );
                    return apiUsageLogDataAccess.findAllPaged(pageRequest)
                            .map(apiUsageLogMapper::toVo);
                })
        );
    }

    @Override
    public ApiUsageSummaryVo getSummary(Date start, Date end, String service) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("統計起訖時間為必填");
        }
        if (start.after(end)) {
            throw new IllegalArgumentException("統計起始時間不可晚於結束時間");
        }
        return transactionExecutor.executeReadOnly(() -> {
            long totalCalls = apiUsageLogDataAccess.countInRange(start, end, service);
            BigDecimal totalCost = apiUsageLogDataAccess.sumEstimatedCostInRange(start, end, service);
            long totalInput = apiUsageLogDataAccess.sumInputAmountInRange(start, end, service);
            return ApiUsageSummaryVo.builder()
                    .totalCalls(totalCalls)
                    .totalCost(totalCost)
                    .totalInput(totalInput)
                    .start(start)
                    .end(end)
                    .service(service)
                    .build();
        });
    }
}
