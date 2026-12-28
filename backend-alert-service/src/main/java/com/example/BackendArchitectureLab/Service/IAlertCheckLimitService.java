package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Vo.AlertCheckLimitVo;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Dto.Query.AlertCheckLimitSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface IAlertCheckLimitService {
    AlertCheckLimitVo getLimitById(UUID id);

    BatchResultVo<AlertCheckLimitVo> getLimitsByIds(List<UUID> ids);

    AlertCheckLimitVo getLimit(String tableName, String column);

    Map<String, Double> getLimitMapByTable(String tableName);

    AlertCheckLimitVo insertLimit(String tableName, String column, double limitValue);

    AlertCheckLimitVo updateLimit(UUID id, UpdateAlertCheckLimitRequest request);

    List<AlertCheckLimitVo> getLimit();

    void deleteLimit(UUID id);

    AlertCheckLimitVo addLimit(CreateAlertCheckLimitRequest request);
    
    /**
     * 搜尋告警檢查限制（支援分頁與條件查詢）
     *
     * @param query 搜尋查詢參數
     * @return 分頁結果
     */
    PageResult<AlertCheckLimitVo> searchAlertCheckLimits(AlertCheckLimitSearchQuery query);

    /**
     * 以分塊方式串流取得告警檢查限制（SSE 格式）
     *
     * @param chunkSize 每個事件包含的資料筆數
     * @return ServerSentEvent 串流
     */
    Flux<ServerSentEvent<List<AlertCheckLimitVo>>> streamAlertCheckLimitsChunked(int chunkSize);
}
