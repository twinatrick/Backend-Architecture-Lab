package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IAquarkDataDataAccess;
import com.example.BackendArchitectureLab.DataAccess.specification.CriteriaApiFilter;
import com.example.BackendArchitectureLab.Dto.Query.AquarkDataSearchQuery;
import com.example.BackendArchitectureLab.Entity.AquarkData;
import com.example.BackendArchitectureLab.Mapper.AquarkDataMapper;
import com.example.BackendArchitectureLab.Service.IAquarkDataQueryService;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkDataRaw;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AverageAquark;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AquarkDataQueryService implements IAquarkDataQueryService {

    /**
     * 水情業務欄位明確白名單（排除 BaseEntity 內部主鍵與稽核欄位，禁止以反射全量公開）。
     */
    private static final List<String> BUSINESS_COLUMNS = List.of(
            "station_id", "CSQ", "trans_time", "rain_d", "moisture", "temperature",
            "echo", "waterSpeedAquark", "isPeak", "v1", "v2", "v3", "v4", "v5", "v6", "v7"
    );

    private static final Set<String> BUSINESS_COLUMN_SET = Set.copyOf(BUSINESS_COLUMNS);

    private static final Map<String, String> BUSINESS_COLUMN_ALIASES = Map.of(
            "stationid", "station_id",
            "transtime", "trans_time",
            "is_peak", "isPeak",
            "ispeak", "isPeak",
            "water_speed_aquark", "waterSpeedAquark",
            "waterspeedaquark", "waterSpeedAquark",
            "csq", "CSQ"
    );

    private static final SearchSortPolicy SEARCH_SORT_POLICY = new SearchSortPolicy(
            BUSINESS_COLUMNS.toArray(String[]::new)
    );

    private final TransactionExecutor transactionExecutor;
    private final IAquarkDataDataAccess aquarkDataDataAccess;
    private final AquarkDataMapper aquarkDataMapper;

    @Override
    public Flux<ServerSentEvent<List<AquarkDataRaw>>> streamAquarkDataChunked(int chunkSize) {
        final int effectiveChunkSize = Math.max(10, Math.min(chunkSize, 1000));

        Flux<ServerSentEvent<List<AquarkDataRaw>>> dataFlux = Flux.<ServerSentEvent<List<AquarkDataRaw>>, Integer>generate(
                () -> 0,
                (page, sink) -> {
                    try {
                        Page<AquarkDataRaw> aquarkPage = transactionExecutor.executeReadOnly(() -> {
                            Page<AquarkData> entityPage = aquarkDataDataAccess.findAllPaged(
                                    PageRequest.of(page, effectiveChunkSize, Sort.by("id").ascending())
                            );

                            if (entityPage.isEmpty()) {
                                return new PageImpl<>(List.<AquarkDataRaw>of(), entityPage.getPageable(), entityPage.getTotalElements());
                            }

                            List<AquarkDataRaw> voList = entityPage.getContent().stream()
                                    .map(aquarkDataMapper::toVo)
                                    .toList();

                            return new PageImpl<>(voList, entityPage.getPageable(), entityPage.getTotalElements());
                        });

                        if (aquarkPage.isEmpty()) {
                            sink.complete();
                            return page;
                        }

                        sink.next(ServerSentEvent.<List<AquarkDataRaw>>builder()
                                .event("chunk")
                                .id(String.valueOf(page))
                                .data(aquarkPage.getContent())
                                .build());

                        if (!aquarkPage.hasNext()) {
                            sink.complete();
                            return page;
                        }

                        return page + 1;
                    } catch (Exception ex) {
                        log.error("Aquark 水情資料 SSE 分塊串流分頁查詢失敗 [page={}]: {}", page, ex.getMessage(), ex);
                        sink.error(ex);
                        return page;
                    }
                }
        ).subscribeOn(Schedulers.boundedElastic());

        ServerSentEvent<List<AquarkDataRaw>> completeEvent = ServerSentEvent.<List<AquarkDataRaw>>builder()
                .event("complete")
                .data(List.of())
                .build();

        Flux<ServerSentEvent<List<AquarkDataRaw>>> streamWithComplete = Flux.concat(dataFlux, Flux.just(completeEvent));

        Flux<ServerSentEvent<List<AquarkDataRaw>>> heartbeatFlux = Flux.interval(Duration.ofSeconds(15))
                .map(tick -> ServerSentEvent.<List<AquarkDataRaw>>builder()
                        .comment("keep-alive")
                        .build());

        return Flux.merge(streamWithComplete, heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .doOnCancel(() -> log.info("客戶端中斷 Aquark 水情資料 SSE 串流連線"))
                .onErrorResume(ex -> {
                    log.error("Aquark 水情資料 SSE 串流處理發生異常: {}", ex.getMessage(), ex);
                    return Flux.just(
                            ServerSentEvent.<List<AquarkDataRaw>>builder()
                                    .event("error")
                                    .comment("串流處理發生異常，請聯繫管理員")
                                    .build()
                    );
                });
    }

    @Override
    public List<String> getColumnNameList() {
        return BUSINESS_COLUMNS;
    }

    @Override
    @Cacheable(
            value = "aquarkAverages",
            key = "#start.time + '_' + #end.time",
            condition = "#start != null && #end != null && !#start.after(#end)",
            sync = true
    )
    public List<AverageAquark> getAverageAquark(Date start, Date end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("查詢起訖時間不可為空");
        }
        if (start.after(end)) {
            throw new IllegalArgumentException("查詢起始時間不可晚於結束時間");
        }
        return transactionExecutor.executeReadOnly(() -> {
            CriteriaApiFilter criteriaAPIFilterStart = new CriteriaApiFilter();
            criteriaAPIFilterStart.setColumnName("trans_time");
            criteriaAPIFilterStart.setType(2);
            criteriaAPIFilterStart.setGreaterThan(true);
            criteriaAPIFilterStart.setEqual(true);
            criteriaAPIFilterStart.setDate(start);
            CriteriaApiFilter criteriaAPIFilterEnd = new CriteriaApiFilter();
            criteriaAPIFilterEnd.setColumnName("trans_time");
            criteriaAPIFilterEnd.setType(2);
            criteriaAPIFilterEnd.setLessThan(true);
            criteriaAPIFilterEnd.setEqual(true);
            criteriaAPIFilterEnd.setDate(end);
            List<CriteriaApiFilter> criteriaAPIFilterList = List.of(criteriaAPIFilterStart, criteriaAPIFilterEnd);
            List<AquarkDataRaw> rawList = queryAquarkDataWithFilter(criteriaAPIFilterList);
            List<AverageAquark> averageList = rawList.stream().map(AquarkDataRaw::toAverageAquark).toList();
            Map<String, List<AverageAquark>> collect = averageList.stream()
                    .collect(Collectors.groupingBy(a -> a.getStation_id() + a.getDate()));
            return collect.values().stream().map(a -> {
                AverageAquark averageAquark = new AverageAquark();
                averageAquark.setStation_id(a.getFirst().getStation_id());
                averageAquark.setDate(a.getFirst().getDate());
                averageAquark.setRain_d((float) a.stream().mapToDouble(AverageAquark::getRain_d).max().orElse(0) / 24);
                averageAquark.setMoisture((float) a.stream().mapToDouble(AverageAquark::getMoisture).average().orElse(0));
                averageAquark.setTemperature((float) a.stream().mapToDouble(AverageAquark::getTemperature).average().orElse(0));
                averageAquark.setEcho((float) a.stream().mapToDouble(AverageAquark::getEcho).average().orElse(0));
                averageAquark.setWaterSpeedAquark((float) a.stream().mapToDouble(AverageAquark::getWaterSpeedAquark).average().orElse(0));
                averageAquark.setV1((float) a.stream().mapToDouble(AverageAquark::getV1).average().orElse(0));
                averageAquark.setV2((float) a.stream().mapToDouble(AverageAquark::getV2).average().orElse(0));
                averageAquark.setV3((float) a.stream().mapToDouble(AverageAquark::getV3).average().orElse(0));
                averageAquark.setV4((float) a.stream().mapToDouble(AverageAquark::getV4).average().orElse(0));
                averageAquark.setV5((float) a.stream().mapToDouble(AverageAquark::getV5).average().orElse(0));
                averageAquark.setV6((float) a.stream().mapToDouble(AverageAquark::getV6).average().orElse(0));
                averageAquark.setV7((float) a.stream().mapToDouble(AverageAquark::getV7).average().orElse(0));
                return averageAquark;
            }).toList();
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<AquarkDataRaw> getAquarkDataWithFilter(List<CriteriaApiFilter> fillterList) {
        return queryAquarkDataWithFilter(fillterList);
    }

    private List<AquarkDataRaw> queryAquarkDataWithFilter(List<CriteriaApiFilter> filterList) {
        if (filterList == null || filterList.isEmpty()) {
            throw new IllegalArgumentException("篩選條件不可為空；無條件查詢請使用分頁搜尋或分塊串流");
        }
        List<CriteriaApiFilter> validatedFilters = validateAndNormalizeFilters(filterList);
        return aquarkDataDataAccess.findByCriteria(validatedFilters).stream().map(aquarkDataMapper::toVo).toList();
    }

    @Cacheable(value = "aquarkData", key = "#aquarkDataRaw.station_id + '_' + #aquarkDataRaw.trans_time", sync = true)
    @Override
    public AquarkDataRaw getAquarkData(AquarkDataRaw aquarkDataRaw) {
        return transactionExecutor.executeReadOnly(() -> {
            AquarkData aquarkData = aquarkDataMapper.toEntity(aquarkDataRaw);
            AquarkData found = getAquarkDataEntity(aquarkData);
            return found == null ? null : aquarkDataMapper.toVo(found);
        });
    }

    @Override
    public PageResult<AquarkDataRaw> searchAquarkData(AquarkDataSearchQuery query) {
        if (query == null) {
            query = new AquarkDataSearchQuery();
        }

        int safeSize = (query.getSize() == null || query.getSize() <= 0) ? 20 : Math.min(query.getSize(), 100);
        int safePage = (query.getPage() == null || query.getPage() < 0) ? 0 : query.getPage();

        String sortBy = normalizeBusinessColumn(query.getSortBy(), true);
        String sortDir = (query.getSortDir() != null && !query.getSortDir().isBlank()) ? query.getSortDir() : "desc";
        SEARCH_SORT_POLICY.validate(sortBy, sortDir);
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(direction, sortBy));

        List<CriteriaApiFilter> filters = query.getFilters() != null && !query.getFilters().isEmpty()
                ? validateAndNormalizeFilters(query.getFilters())
                : List.of();
        return transactionExecutor.executeReadOnly(() -> {
            Page<AquarkData> entityPage = aquarkDataDataAccess.findByCriteriaPaged(filters, pageable);
            List<AquarkDataRaw> voList = entityPage.getContent().stream()
                    .map(aquarkDataMapper::toVo)
                    .toList();
            return PageResult.of(entityPage, voList);
        });
    }

    private List<CriteriaApiFilter> validateAndNormalizeFilters(List<CriteriaApiFilter> filters) {
        List<CriteriaApiFilter> validated = new ArrayList<>(filters.size());
        for (CriteriaApiFilter filter : filters) {
            if (filter == null || filter.getColumnName() == null || filter.getColumnName().isBlank()) {
                throw new IllegalArgumentException("水情篩選欄位名稱不可為空");
            }
            String canonical = normalizeBusinessColumn(filter.getColumnName().trim(), false);
            if (!BUSINESS_COLUMN_SET.contains(canonical)) {
                throw new IllegalArgumentException("不支援的水情篩選欄位: " + filter.getColumnName());
            }
            if (!canonical.equals(filter.getColumnName())) {
                filter.setColumnName(canonical);
            }
            validated.add(filter);
        }
        return validated;
    }

    private String normalizeBusinessColumn(String column, boolean defaultToTransTime) {
        if (column == null || column.isBlank()) {
            return defaultToTransTime ? "trans_time" : "";
        }
        String trimmed = column.trim();
        if (BUSINESS_COLUMN_SET.contains(trimmed)) {
            return trimmed;
        }
        String mapped = BUSINESS_COLUMN_ALIASES.get(trimmed.toLowerCase(Locale.ROOT));
        return mapped != null ? mapped : trimmed;
    }

    private AquarkData getAquarkDataEntity(AquarkData aquarkData) {
        if (aquarkData.getStation_id() == null || aquarkData.getTrans_time() == null) {
            return null;
        }
        List<AquarkData> aquarkDataList = aquarkDataDataAccess.findByStationIdAndTransTime(aquarkData.getStation_id(), aquarkData.getTrans_time());
        return aquarkDataList.isEmpty() ? null : aquarkDataList.getFirst();
    }
}
