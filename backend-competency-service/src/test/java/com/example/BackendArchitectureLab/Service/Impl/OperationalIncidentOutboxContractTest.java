package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.ICompensationEventLogDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentOutboxDataAccess;
import com.example.BackendArchitectureLab.DataAccess.Impl.CompensationEventLogDataAccessImpl;
import com.example.BackendArchitectureLab.DataAccess.Impl.OperationalIncidentOutboxDataAccessImpl;
import com.example.BackendArchitectureLab.Entity.CompensationEventLog;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import com.example.BackendArchitectureLab.Event.CompensationEventLogStatus;
import com.example.BackendArchitectureLab.Repository.CompensationEventLogRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentOutboxRepository;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        CompensationEventLogDataAccessImpl.class,
        OperationalIncidentOutboxDataAccessImpl.class,
        TransactionExecutor.class
})
class OperationalIncidentOutboxContractTest {

    private static final String REPORTER_TOKEN = "competency-high-entropy-reporter-secret-012345";

    @Autowired
    private CompensationEventLogRepository eventLogRepository;

    @Autowired
    private ICompensationEventLogDataAccess eventLogDataAccess;

    @Autowired
    private OperationalIncidentOutboxRepository outboxRepository;

    @Autowired
    private IOperationalIncidentOutboxDataAccess outboxDataAccess;

    @Autowired
    private TransactionExecutor transactionExecutor;

    private MutableClock mutableClock;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        eventLogRepository.deleteAll();
        mutableClock = new MutableClock(Instant.parse("2026-12-21T00:00:00Z"));
    }

    @Test
    void markDeadAndIncidentOutboxShouldCommitOrRollbackAtomicallyAndDispatchOutsideTransaction() throws Exception {
        AtomicInteger responseCode = new AtomicInteger(503);
        AtomicBoolean txActiveDuringHttp = new AtomicBoolean(true);
        List<String> receivedTokens = new CopyOnWriteArrayList<>();
        List<String> receivedBodies = new CopyOnWriteArrayList<>();

        HttpServer alertStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        alertStub.createContext("/incidents/inner/report", exchange -> {
            txActiveDuringHttp.set(TransactionSynchronizationManager.isActualTransactionActive());
            receivedTokens.add(exchange.getRequestHeaders().getFirst("X-Incident-Reporter-Token"));
            receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            int status = responseCode.get();
            byte[] resp = "{\"code\":200}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        alertStub.start();

        try {
            OperationalIncidentReporterClient client = new OperationalIncidentReporterClient(
                    new ObjectMapper(),
                    "http://127.0.0.1:" + alertStub.getAddress().getPort(),
                    REPORTER_TOKEN,
                    2000,
                    3000,
                    mutableClock
            );
            OperationalIncidentOutboxService outboxService = new OperationalIncidentOutboxService(
                    outboxDataAccess,
                    client,
                    transactionExecutor,
                    mutableClock
            );

            // 1. 驗證相同本地交易回滾：若待報 Outbox 寫入失敗，DEAD 狀態亦一併回滾不產生孤兒 DEAD
            UUID rollbackEventId = saveClaimedEventLog("worker-a", 1L);
            CompensationStateService failingStateService = new CompensationStateService(
                    eventLogDataAccess,
                    new OperationalIncidentOutboxService(outboxDataAccess, client, transactionExecutor, mutableClock) {
                        @Override
                        public void enqueueInCurrentTransaction(
                                String sourceEventKey,
                                String incidentType,
                                String errorCode,
                                String faultScope,
                                String summary,
                                String diagnosticSample,
                                Date occurredAt) {
                            throw new IllegalStateException("Simulated outbox DB failure");
                        }
                    },
                    transactionExecutor
            );

            assertThatThrownBy(() -> failingStateService.markDead(rollbackEventId, "worker-a", 1L, "fatal error"))
                    .isInstanceOf(IllegalStateException.class);
            CompensationEventLog afterRollback = eventLogRepository.findByEventId(rollbackEventId).orElseThrow();
            assertThat(afterRollback.getStatus()).isEqualTo(CompensationEventLogStatus.PROCESSING);
            assertThat(outboxRepository.count()).isZero();

            // 2. 驗證正常 markDead 同交易落庫 DEAD + PENDING 待報紀錄
            UUID deadEventId = saveClaimedEventLog("worker-b", 2L);
            CompensationStateService stateService = new CompensationStateService(
                    eventLogDataAccess,
                    outboxService,
                    transactionExecutor
            );
            stateService.markDead(deadEventId, "worker-b", 2L, "Bearer secret-123 restore failed");

            assertThat(eventLogRepository.findByEventId(deadEventId).orElseThrow().getStatus())
                    .isEqualTo(CompensationEventLogStatus.DEAD);
            List<OperationalIncidentOutbox> queued = outboxRepository.findAll();
            assertThat(queued).hasSize(1);
            assertThat(queued.get(0).getStatus()).isEqualTo("PENDING");
            assertThat(queued.get(0).getDiagnosticSample()).doesNotContain("secret-123");

            // 3. alert-service 暫時 503 時：背景 HTTP 在交易外執行，紀錄轉 FAILED 並保留（超過 40 天亦不被清理 OPS-17）
            assertThat(outboxService.dispatchPendingOutbox()).isZero();
            assertThat(txActiveDuringHttp.get()).isFalse();
            assertThat(receivedTokens).containsExactly(REPORTER_TOKEN);

            mutableClock.advance(Duration.ofDays(40));
            assertThat(outboxService.purgeReportedOutbox()).isZero();
            assertThat(outboxRepository.count()).isEqualTo(1L);

            // 4. alert-service 恢復 200 後成功回報轉 REPORTED，滿 30 天後才會被保留期清理
            responseCode.set(200);
            assertThat(outboxService.dispatchPendingOutbox()).isEqualTo(1);
            assertThat(outboxRepository.findAll().get(0).getStatus()).isEqualTo("REPORTED");
            assertThat(receivedBodies.get(1)).contains("comp-event-dead:" + deadEventId);

            mutableClock.advance(Duration.ofDays(31));
            assertThat(outboxService.purgeReportedOutbox()).isEqualTo(1);
            assertThat(outboxRepository.count()).isZero();
        } finally {
            alertStub.stop(0);
        }
    }

    private UUID saveClaimedEventLog(String ownerId, Long fencingVersion) {
        UUID eventId = UUID.randomUUID();
        Date now = Date.from(mutableClock.instant());
        CompensationEventLog logEntry = new CompensationEventLog();
        logEntry.setEventId(eventId);
        logEntry.setTransactionId(UUID.randomUUID());
        logEntry.setStatus(CompensationEventLogStatus.PROCESSING);
        logEntry.setAttemptCount(3);
        logEntry.setReceivedAt(now);
        logEntry.setProcessingAt(now);
        logEntry.setLeaseUntil(Date.from(mutableClock.instant().plusSeconds(60)));
        logEntry.setOwnerId(ownerId);
        logEntry.setFencingVersion(fencingVersion);
        eventLogRepository.saveAndFlush(logEntry);
        return eventId;
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
