package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.CatalogCheckDataAccess;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Entity.CatalogCheckIssue;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Mapper.CatalogCheckMapperImpl;
import com.example.BackendArchitectureLab.Repository.CatalogCheckBatchRepository;
import com.example.BackendArchitectureLab.Repository.CatalogCheckIssueRepository;
import com.example.BackendArchitectureLab.Service.ICatalogCheckService;
import com.example.BackendArchitectureLab.Util.CatalogCheckEngine;
import com.example.BackendArchitectureLab.Util.CatalogCsvReader;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import jakarta.persistence.EntityManager;
import org.hibernate.engine.spi.SessionImplementor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@DataJpaTest(showSql = false)
@ActiveProfiles("test")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        CatalogCheckService.class,
        CatalogCheckDataAccess.class,
        CatalogCheckMapperImpl.class,
        CatalogCsvReader.class,
        CatalogCheckEngine.class,
        TransactionExecutor.class
})
class CatalogCheckPersistenceTest {

    @Autowired
    private ICatalogCheckService service;

    @Autowired
    private CatalogCheckBatchRepository batches;

    @Autowired
    private CatalogCheckIssueRepository issues;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private TransactionExecutor transactions;

    @MockitoSpyBean
    private CatalogCheckDataAccess dataAccess;

    @AfterEach
    void cleanSyntheticTestDatabase() {
        issues.deleteAll();
        batches.deleteAll();
    }

    @Test
    void roundTripSearchAndStreamIsolateOwnersWithoutRecomputing() {
        UUID owner = UUID.randomUUID();
        UUID otherOwner = UUID.randomUUID();

        var first = service.create(owner, csv("A,商品,100"), csv("B,商品,100"), PriceType.PURCHASE_COST);
        var second = service.create(owner, csv("A,商品,100"), csv("A,商品,100"), PriceType.SELLING_PRICE);
        service.create(otherOwner, csv("A,商品,100"), csv("A,商品,120"), PriceType.SELLING_PRICE);

        var loaded = service.get(owner, first.getId());
        assertThat(loaded).usingRecursiveComparison().ignoringFields("createdAt").isEqualTo(first);
        assertThat(loaded.getCreatedAt().getTime()).isEqualTo(first.getCreatedAt().getTime());

        assertThatThrownBy(() -> service.get(otherOwner, first.getId()))
                .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(404));

        CatalogCheckSearchQuery query = new CatalogCheckSearchQuery();
        query.setStatus(Status.PASSED);
        var page = service.search(owner, query);
        assertThat(page.getTotalElements()).isEqualTo(1L);
        assertThat(page.getContent().getFirst().getId()).isEqualTo(second.getId());
    }

    @Test
    void streamSubscribesUpstreamOnceAcrossMultiChunkEmptyCancelAndErrorPaths() {
        UUID owner = UUID.randomUUID();
        UUID emptyOwner = UUID.randomUUID();

        for (int index = 0; index < 25; index++) {
            service.create(owner, csv("A,商品,100"), csv("A,商品,120"), PriceType.SELLING_PRICE);
        }

        // 1. 多分塊（25 筆、chunkSize=10 -> 10 + 10 + 5 共 3 次 chunk 查詢，無雙重訂閱翻倍為 6 次）
        clearInvocations(dataAccess);
        List<ServerSentEvent<List<CatalogCheckReportVo>>> multiEvents = service.stream(owner, 10).collectList().block();
        assertThat(multiEvents).isNotNull();
        assertThat(multiEvents.stream().filter(event -> "chunk".equals(event.event())).count()).isEqualTo(3L);
        assertThat(multiEvents.getLast().event()).isEqualTo("complete");
        verify(dataAccess, times(3)).findNextOwnedChunk(eq(owner), any(), eq(10));

        // 2. 空資料（0 筆 -> 1 次查詢後直接 complete）
        clearInvocations(dataAccess);
        List<ServerSentEvent<List<CatalogCheckReportVo>>> emptyEvents = service.stream(emptyOwner, 10).collectList().block();
        assertThat(emptyEvents).hasSize(1);
        assertThat(emptyEvents.getFirst().event()).isEqualTo("complete");
        verify(dataAccess, times(1)).findNextOwnedChunk(eq(emptyOwner), any(), eq(10));

        // 3. 客戶端提前取消（讀取第 1 個 chunk 後立即 cancel -> 僅執行 1 次查詢，不繼續拉取後續分塊）
        clearInvocations(dataAccess);
        StepVerifier.create(service.stream(owner, 10))
                .expectNextMatches(event -> "chunk".equals(event.event()) && event.data() != null && event.data().size() == 10)
                .thenCancel()
                .verify();
        verify(dataAccess, times(1)).findNextOwnedChunk(eq(owner), any(), eq(10));

        // 4. 中途異常終止（第 2 次分塊拋出例外 -> 收到第 1 個 chunk 與 error 事件後乾淨結束，不重複訂閱）
        clearInvocations(dataAccess);
        AtomicInteger callCount = new AtomicInteger();
        doAnswer(invocation -> {
            if (callCount.incrementAndGet() == 2) {
                throw new IllegalStateException("模擬串流中途資料庫失敗");
            }
            return invocation.callRealMethod();
        }).when(dataAccess).findNextOwnedChunk(eq(owner), any(), eq(10));

        StepVerifier.create(service.stream(owner, 10))
                .expectNextMatches(event -> "chunk".equals(event.event()))
                .expectNextMatches(event -> "error".equals(event.event()))
                .verifyComplete();
        verify(dataAccess, times(2)).findNextOwnedChunk(eq(owner), any(), eq(10));
    }

    @Test
    void subBatchSnapshotProjectionLoadsFiftyFiveBatchesWithoutManagedIssueEntities() {
        UUID owner = UUID.randomUUID();
        for (int index = 0; index < 55; index++) {
            service.create(owner, csv("A,商品,100"), csv("A,商品,125\nNEW-" + index + ",新品,50"), PriceType.SELLING_PRICE);
        }

        clearInvocations(dataAccess);
        CatalogCheckSearchQuery query = new CatalogCheckSearchQuery();
        query.setSize(55);
        transactions.executeReadOnly(() -> {
            var page = service.search(owner, query);
            assertThat(page.getContent()).hasSize(55);
            assertThat(page.getContent()).allSatisfy(report -> assertThat(report.getIssues()).hasSize(2));
            // 55 個 batchId 按 ISSUE_BATCH_QUERY_SIZE=50 分段查詢，仍只呼叫 1 次 DataAccess 聚合入口（內部拆為 50+5 兩段輕量投影查詢）
            verify(dataAccess, times(1)).findIssueSnapshotsByBatchIds(anyList());

            SessionImplementor session = entityManager.unwrap(SessionImplementor.class);
            long managedIssueCount = session.getPersistenceContext().getEntitiesByKey().keySet().stream()
                    .filter(key -> CatalogCheckIssue.class.getName().equals(key.getEntityName()))
                    .count();
            assertThat(managedIssueCount).isZero();
            return null;
        });
    }

    @Test
    void repeatSubmissionCreatesIndependentReportsAndInvalidOrOversizedInputWritesNothing() {
        UUID owner = UUID.randomUUID();
        var first = service.create(owner, csv("A,商品,100"), csv("A,商品,100"), PriceType.SELLING_PRICE);
        var second = service.create(owner, csv("A,商品,100"), csv("A,商品,100"), PriceType.SELLING_PRICE);

        assertThat(first.getId()).isNotEqualTo(second.getId());
        assertThat(batches.count()).isEqualTo(2);

        assertThatThrownBy(() -> service.create(owner, csv("A,商品,0"), csv("A,商品,100"), PriceType.SELLING_PRICE))
                .isInstanceOf(AppException.class);
        String overRows = "A,商品,100\n".repeat(500) + "B,商品,100";
        assertThatThrownBy(() -> service.create(owner, csv("A,商品,100"), csv(overRows), PriceType.SELLING_PRICE))
                .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(413));

        assertThat(batches.count()).isEqualTo(2);
        assertThat(issues.count()).isZero();
    }

    @Test
    void failureAfterIssueInsertRollsBackBothTables() {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("模擬明細寫入後的失敗");
        }).when(dataAccess).saveIssues(anyList());

        assertThatThrownBy(() -> service.create(UUID.randomUUID(), csv("A,商品,100"), csv("A,商品,120"), PriceType.SELLING_PRICE))
                .isInstanceOf(IllegalStateException.class);

        assertThat(batches.count()).isZero();
        assertThat(issues.count()).isZero();
    }

    private MockMultipartFile csv(String rows) {
        return new MockMultipartFile("file", "synthetic.csv", "text/csv", ("sku,name,price\n" + rows).getBytes(StandardCharsets.UTF_8));
    }
}
