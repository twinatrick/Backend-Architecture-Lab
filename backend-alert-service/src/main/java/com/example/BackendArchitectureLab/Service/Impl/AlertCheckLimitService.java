package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.AlertCheckLimitSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.ResourceNotFoundException;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Service.IAlertCheckLimitService;
import com.example.BackendArchitectureLab.Util.BatchCacheHelper;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.DataAccess.IAlertCheckLimitDataAccess;
import com.example.BackendArchitectureLab.Mapper.AlertCheckLimitMapper;
import com.example.BackendArchitectureLab.Vo.AlertCheckLimitVo;
import com.example.BackendArchitectureLab.Vo.BatchResultVo;
import com.example.BackendArchitectureLab.Entity.AlertCheckLimit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.example.BackendArchitectureLab.Util.TransactionExecutor;

@Slf4j
@Service
@RequiredArgsConstructor
public class AlertCheckLimitService implements IAlertCheckLimitService {
    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            "id", "tableName", "columnName", "limitValue",
            "createdBy", "updatedBy", "createdTime", "updatedTime"
    );

    private final TransactionExecutor transactionExecutor;
    private final IAlertCheckLimitDataAccess alertCheckLimitDataAccess;
    private final AlertCheckLimitMapper alertCheckLimitMapper;
    private final CacheManager cacheManager;
    private final CacheExecutor cacheExecutor;

    @Override
    @Cacheable(value = "alertCheckLimits", key = "#id")
    public AlertCheckLimitVo getLimitById(UUID id) {
        return transactionExecutor.executeReadOnly(() ->
                alertCheckLimitDataAccess.findById(id)
                        .map(alertCheckLimitMapper::toVo)
                        .orElseThrow(() -> new ResourceNotFoundException("找不到指定的告警限制：" + id))
        );
    }

    @Override
    public BatchResultVo<AlertCheckLimitVo> getLimitsByIds(List<UUID> ids) {
        return BatchCacheHelper.fetchBatchWithCache(
                cacheManager,
                "alertCheckLimits",
                ids,
                missingIds -> transactionExecutor.executeReadOnly(() -> {
                    List<AlertCheckLimit> entities = alertCheckLimitDataAccess.findAllById(new ArrayList<>(missingIds));
                    List<AlertCheckLimitVo> vos = new ArrayList<>();
                    for (AlertCheckLimit entity : entities) {
                        vos.add(alertCheckLimitMapper.toVo(entity));
                    }
                    return vos;
                }),
                AlertCheckLimitVo::getId
        );
    }

    @Override
    @Cacheable(value = "alertCheckLimit", key = "#tableName + '.' + #column", sync = true)
    public AlertCheckLimitVo getLimit(String tableName, String column) {
        return transactionExecutor.executeReadOnly(() -> {
            AlertCheckLimit limit = getLimitEntity(tableName, column);
            return limit == null ? null : alertCheckLimitMapper.toVo(limit);
        });
    }

    @Override
    public Map<String, Double> getLimitMapByTable(String tableName) {
        if (tableName == null || tableName.isBlank()) {
            throw new IllegalArgumentException("資料表名稱不可為空");
        }
        return transactionExecutor.executeReadOnly(() -> {
            List<AlertCheckLimit> limits = alertCheckLimitDataAccess.findByTableName(tableName);
            Map<String, Double> limitMap = new LinkedHashMap<>();
            for (AlertCheckLimit limit : limits) {
                if (limit.getColumnName() != null && !limit.getColumnName().isBlank()) {
                    limitMap.putIfAbsent(limit.getColumnName(), limit.getLimitValue());
                }
            }
            return Collections.unmodifiableMap(limitMap);
        });
    }

    @Override
    @Transactional
    @Caching(put = {
        @CachePut(value = "alertCheckLimit", key = "#tableName + '.' + #column"),
        @CachePut(value = "alertCheckLimits", key = "#result.id", condition = "#result != null && #result.id != null")
    })
    public AlertCheckLimitVo insertLimit(String tableName, String column, double limitValue) {
        return doInsertLimit(tableName, column, limitValue);
    }

    private AlertCheckLimitVo doInsertLimit(String tableName, String column, double limitValue) {
        validateLimitFields(tableName, column, limitValue);
        AlertCheckLimit alertCheckLimit = new AlertCheckLimit();
        alertCheckLimit.setTableName(tableName);
        alertCheckLimit.setColumnName(column);
        alertCheckLimit.setLimitValue(limitValue);
        List<AlertCheckLimit> limitList = alertCheckLimitDataAccess.findByTableNameAndColumnName(
                alertCheckLimit.getTableName(),
                alertCheckLimit.getColumnName()
        );
        if (limitList.isEmpty()) {
            AlertCheckLimit limit = alertCheckLimitDataAccess.save(alertCheckLimit);
            return alertCheckLimitMapper.toVo(limit);
        }
        AlertCheckLimit limit = limitList.getFirst();
        limit.setLimitValue(limitValue);
        AlertCheckLimit saved = alertCheckLimitDataAccess.save(limit);
        return alertCheckLimitMapper.toVo(saved);
    }

    @Override
    @Transactional
    @Caching(put = {
        @CachePut(value = "alertCheckLimit", key = "#request.tableName + '.' + #request.columnName"),
        @CachePut(value = "alertCheckLimits", key = "#result.id", condition = "#result != null && #result.id != null")
    })
    public AlertCheckLimitVo addLimit(CreateAlertCheckLimitRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("告警限制資料不得為空");
        }
        validateLimitFields(request.getTableName(), request.getColumnName(), request.getLimitValue());
        return doInsertLimit(
                request.getTableName(),
                request.getColumnName(),
                request.getLimitValue()
        );
    }

    @Override
    @Transactional
    @Caching(evict = {
        @CacheEvict(value = "alertCheckLimits", key = "#id", condition = "#id != null"),
        @CacheEvict(value = "alertCheckLimit", key = "#request.tableName + '.' + #request.columnName", condition = "#request != null")
    })
    public AlertCheckLimitVo updateLimit(UUID id, UpdateAlertCheckLimitRequest request) {
        if (id == null) {
            throw new IllegalArgumentException("告警限制 ID 不得為空");
        }
        if (request == null) {
            throw new IllegalArgumentException("告警限制更新資料不得為空");
        }
        validateLimitFields(request.getTableName(), request.getColumnName(), request.getLimitValue());
        AlertCheckLimit existing = alertCheckLimitDataAccess.findById(id)
                .orElseThrow(() -> new AppException("NOT_FOUND", "找不到指定的告警限制", 404));
        String previousLimitKey = existing.getTableName() + "." + existing.getColumnName();
        existing.setTableName(request.getTableName());
        existing.setColumnName(request.getColumnName());
        existing.setLimitValue(request.getLimitValue());
        AlertCheckLimit updated = alertCheckLimitDataAccess.save(existing);
        String currentLimitKey = updated.getTableName() + "." + updated.getColumnName();
        if (!previousLimitKey.equals(currentLimitKey)) {
            cacheExecutor.evict("alertCheckLimit", previousLimitKey);
        }
        return alertCheckLimitMapper.toVo(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AlertCheckLimitVo> getLimit() {
        return alertCheckLimitDataAccess.findAll().stream().map(alertCheckLimitMapper::toVo).toList();
    }

    @Override
    @Transactional
    @CacheEvict(value = "alertCheckLimits", key = "#id", condition = "#id != null")
    public void deleteLimit(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("告警限制 ID 不得為空");
        }
        AlertCheckLimit existing = alertCheckLimitDataAccess.findById(id)
                .orElseThrow(() -> new AppException("NOT_FOUND", "找不到指定的告警限制", 404));
        String limitKey = existing.getTableName() + "." + existing.getColumnName();
        alertCheckLimitDataAccess.delete(existing);
        cacheExecutor.evict("alertCheckLimit", limitKey);
    }

    private void validateLimitFields(String tableName, String columnName, Double limitValue) {
        if (tableName == null || tableName.isBlank()) {
            throw new IllegalArgumentException("目標資料表名稱不得為空白");
        }
        if (columnName == null || columnName.isBlank()) {
            throw new IllegalArgumentException("目標監控欄位名稱不得為空白");
        }
        if (limitValue == null || !Double.isFinite(limitValue)) {
            throw new IllegalArgumentException("檢測限制閾值必須為有效數值");
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public PageResult<AlertCheckLimitVo> searchAlertCheckLimits(AlertCheckLimitSearchQuery query) {
        // 驗證排序欄位與方向
        SEARCH_SORT_POLICY.validate(query.getSortBy(), query.getSortDir());
        
        // 執行分頁查詢
        Page<AlertCheckLimit> page = alertCheckLimitDataAccess.searchAlertCheckLimits(query);
        
        // 轉換為 VO
        List<AlertCheckLimitVo> content = page.getContent().stream()
                .map(alertCheckLimitMapper::toVo)
                .toList();
        
        return PageResult.of(page, content);
    }

    @Override
    public Flux<ServerSentEvent<List<AlertCheckLimitVo>>> streamAlertCheckLimitsChunked(int chunkSize) {
        final int effectiveChunkSize = Math.max(10, Math.min(chunkSize, 1000));

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> dataFlux = Flux.<ServerSentEvent<List<AlertCheckLimitVo>>, Integer>generate(
                () -> 0,
                (page, sink) -> {
                    try {
                        Page<AlertCheckLimit> alertPage = transactionExecutor.executeReadOnly(() ->
                                alertCheckLimitDataAccess.findAllPaged(PageRequest.of(page, effectiveChunkSize, Sort.by("id").ascending()))
                        );

                        if (alertPage.isEmpty()) {
                            sink.complete();
                            return page;
                        }

                        List<AlertCheckLimitVo> voList = alertPage.getContent().stream()
                                .map(alertCheckLimitMapper::toVo)
                                .toList();

                        sink.next(ServerSentEvent.<List<AlertCheckLimitVo>>builder()
                                .event("chunk")
                                .id(String.valueOf(page))
                                .data(voList)
                                .build());

                        if (!alertPage.hasNext()) {
                            sink.complete();
                            return page;
                        }
                        return page + 1;
                    } catch (Exception ex) {
                        log.error("告警檢查限制 SSE 資料串流查詢失敗 [page={}]: {}", page, ex.getMessage(), ex);
                        sink.error(ex);
                        return page;
                    }
                }
        ).subscribeOn(Schedulers.boundedElastic());

        ServerSentEvent<List<AlertCheckLimitVo>> completeEvent = ServerSentEvent.<List<AlertCheckLimitVo>>builder()
                .event("complete")
                .data(List.of())
                .build();

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> streamWithComplete = Flux.concat(dataFlux, Flux.just(completeEvent));

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> heartbeatFlux = Flux.interval(Duration.ofSeconds(15))
                .map(sequence -> ServerSentEvent.<List<AlertCheckLimitVo>>builder()
                        .comment("keep-alive")
                        .build());

        return Flux.merge(streamWithComplete, heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .doOnCancel(() -> log.info("客戶端中斷告警檢查限制 SSE 串流連線"))
                .onErrorResume(ex -> {
                    log.error("告警檢查限制 SSE 串流處理發生異常: {}", ex.getMessage(), ex);
                    return Flux.just(ServerSentEvent.<List<AlertCheckLimitVo>>builder()
                            .event("error")
                            .comment(ex.getMessage() != null ? ex.getMessage() : "Unknown streaming error")
                            .data(List.of())
                            .build());
                });
    }

    private AlertCheckLimit getLimitEntity(String tableName, String column) {
        List<AlertCheckLimit> limits = alertCheckLimitDataAccess.findByTableNameAndColumnName(tableName, column);
        if (limits.isEmpty()) {
            return null;
        }
        return limits.getFirst();
    }
}
