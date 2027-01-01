package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Bo.CatalogCheckIssueSnapshot;
import com.example.BackendArchitectureLab.DataAccess.CatalogCheckDataAccess;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Entity.CatalogCheckBatch;
import com.example.BackendArchitectureLab.Entity.CatalogCheckIssue;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Mapper.CatalogCheckMapper;
import com.example.BackendArchitectureLab.Service.ICatalogCheckService;
import com.example.BackendArchitectureLab.Util.CatalogCheckEngine;
import com.example.BackendArchitectureLab.Util.CatalogCsvReader;
import com.example.BackendArchitectureLab.Util.SearchSortPolicy;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.CatalogCheckIssueVo;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogCheckService implements ICatalogCheckService {
    private static final SearchSortPolicy SORT_POLICY = new SearchSortPolicy(
            "id",
            "createdTime",
            "status",
            "priceType",
            "totalRows",
            "validRows",
            "errorCount",
            "warningCount",
            "infoCount"
    );

    private final CatalogCsvReader reader;
    private final CatalogCheckEngine engine;
    private final CatalogCheckDataAccess dataAccess;
    private final CatalogCheckMapper mapper;
    private final TransactionExecutor transactions;

    @Override
    public CatalogCheckReportVo create(UUID ownerId, MultipartFile baseline, MultipartFile candidate, PriceType priceType) {
        if (ownerId == null || priceType == null) {
            throw new AppException("INVALID_REQUEST", "必須提供擁有者及價格種類", 400);
        }
        reader.validateRequestSize(baseline, candidate);
        CatalogCheckReportVo result = engine.check(
                reader.read(baseline, "baseline"),
                reader.read(candidate, "candidate"),
                priceType
        );
        return transactions.executeWritable(() -> {
            CatalogCheckBatch batch = mapper.toBatch(result);
            batch.setOwnerId(ownerId);
            CatalogCheckBatch saved = dataAccess.saveBatch(batch);
            List<CatalogCheckIssue> details = new ArrayList<>();
            for (int index = 0; index < result.getIssues().size(); index++) {
                CatalogCheckIssue issue = mapper.toIssue(result.getIssues().get(index));
                issue.setBatchId(saved.getId());
                issue.setIssueOrder(index);
                details.add(issue);
            }
            dataAccess.saveIssues(details);
            CatalogCheckReportVo response = mapper.toVo(saved);
            response.setIssues(result.getIssues());
            return response;
        });
    }

    @Override
    public CatalogCheckReportVo get(UUID ownerId, UUID id) {
        if (ownerId == null || id == null) {
            throw new AppException("INVALID_REQUEST", "必須提供擁有者及批次識別碼", 400);
        }
        return transactions.executeReadOnly(() -> {
            CatalogCheckBatch batch = dataAccess.findOwned(ownerId, id)
                    .orElseThrow(() -> new AppException("NOT_FOUND", "找不到報告", 404));
            CatalogCheckReportVo report = mapper.toVo(batch);
            report.setIssues(dataAccess.findIssueSnapshots(batch.getId()).stream().map(mapper::toVo).toList());
            return report;
        });
    }

    @Override
    public PageResult<CatalogCheckReportVo> search(UUID ownerId, CatalogCheckSearchQuery query) {
        if (ownerId == null) {
            throw new AppException("INVALID_REQUEST", "必須提供擁有者", 400);
        }
        CatalogCheckSearchQuery effective = query != null ? query : new CatalogCheckSearchQuery();
        String sortBy = (effective.getSortBy() == null || effective.getSortBy().isBlank())
                ? "createdTime"
                : effective.getSortBy();
        String sortDir = (effective.getSortDir() == null || effective.getSortDir().isBlank())
                ? "desc"
                : effective.getSortDir();
        SORT_POLICY.validate(sortBy, sortDir);
        Sort sort = "asc".equalsIgnoreCase(sortDir)
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();
        PageRequest pageable = PageRequest.of(effective.getPage(), effective.getSize(), sort);
        return transactions.executeReadOnly(() -> {
            Page<CatalogCheckBatch> page = dataAccess.searchOwned(
                    ownerId,
                    effective.getPriceType(),
                    effective.getStatus(),
                    pageable
            );
            List<CatalogCheckReportVo> content = attachIssues(page.getContent());
            return PageResult.<CatalogCheckReportVo>builder()
                    .content(content)
                    .totalElements(page.getTotalElements())
                    .totalPages(page.getTotalPages())
                    .currentPage(page.getNumber())
                    .pageSize(page.getSize())
                    .hasNext(page.hasNext())
                    .hasPrevious(page.hasPrevious())
                    .isFirst(page.isFirst())
                    .isLast(page.isLast())
                    .build();
        });
    }

    @Override
    public Flux<ServerSentEvent<List<CatalogCheckReportVo>>> stream(UUID ownerId, int chunkSize) {
        if (ownerId == null) {
            return Flux.just(ServerSentEvent.<List<CatalogCheckReportVo>>builder()
                    .event("error")
                    .comment("必須提供擁有者")
                    .build());
        }
        int safeChunkSize = Math.max(10, Math.min(chunkSize, 1000));
        Flux<ServerSentEvent<List<CatalogCheckReportVo>>> dataFlux = Flux.<ServerSentEvent<List<CatalogCheckReportVo>>, StreamCursor>generate(
                () -> new StreamCursor(null, 0),
                (state, sink) -> {
                    List<CatalogCheckReportVo> vos = transactions.executeReadOnly(() -> {
                        List<CatalogCheckBatch> batches = dataAccess.findNextOwnedChunk(ownerId, state.cursor(), safeChunkSize);
                        return attachIssues(batches);
                    });
                    if (!vos.isEmpty()) {
                        sink.next(ServerSentEvent.<List<CatalogCheckReportVo>>builder()
                                .id(String.valueOf(state.chunkIndex()))
                                .event("chunk")
                                .data(vos)
                                .build());
                    }
                    if (vos.size() < safeChunkSize) {
                        sink.complete();
                        return state;
                    }
                    UUID nextCursor = vos.getLast().getId();
                    return new StreamCursor(nextCursor, state.chunkIndex() + 1);
                }
        ).subscribeOn(Schedulers.boundedElastic());

        Flux<ServerSentEvent<List<CatalogCheckReportVo>>> completeFlux = Flux.just(
                ServerSentEvent.<List<CatalogCheckReportVo>>builder()
                        .event("complete")
                        .data(List.of())
                        .build()
        );
        Flux<ServerSentEvent<List<CatalogCheckReportVo>>> mainStream = dataFlux.concatWith(completeFlux);
        Flux<ServerSentEvent<List<CatalogCheckReportVo>>> heartbeatFlux = Flux.interval(Duration.ofSeconds(15))
                .map(tick -> ServerSentEvent.<List<CatalogCheckReportVo>>builder().comment("keep-alive").build());
        return Flux.merge(mainStream, heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .onErrorResume(error -> Flux.just(
                        ServerSentEvent.<List<CatalogCheckReportVo>>builder()
                                .event("error")
                                .comment("串流讀取發生異常")
                                .build()
                ));
    }

    private List<CatalogCheckReportVo> attachIssues(List<CatalogCheckBatch> batches) {
        if (batches.isEmpty()) {
            return List.of();
        }
        List<UUID> batchIds = batches.stream().map(CatalogCheckBatch::getId).toList();
        Map<UUID, List<CatalogCheckIssueVo>> grouped = new LinkedHashMap<>();
        for (CatalogCheckIssueSnapshot issue : dataAccess.findIssueSnapshotsByBatchIds(batchIds)) {
            grouped.computeIfAbsent(issue.batchId(), ignored -> new ArrayList<>()).add(mapper.toVo(issue));
        }
        return batches.stream().map(batch -> {
            CatalogCheckReportVo report = mapper.toVo(batch);
            report.setIssues(List.copyOf(grouped.getOrDefault(batch.getId(), List.of())));
            return report;
        }).toList();
    }

    private record StreamCursor(UUID cursor, int chunkIndex) {
    }
}
