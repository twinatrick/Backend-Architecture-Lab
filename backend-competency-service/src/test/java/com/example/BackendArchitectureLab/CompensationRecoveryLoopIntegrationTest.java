package com.example.BackendArchitectureLab;

import com.example.BackendArchitectureLab.DataAccess.Impl.CompensationEventLogDataAccessImpl;
import com.example.BackendArchitectureLab.Entity.CompensationEventLog;
import com.example.BackendArchitectureLab.Repository.CompensationEventLogRepository;
import com.example.BackendArchitectureLab.Service.CompensationEventProcessor;
import com.example.BackendArchitectureLab.Service.ICompensationRestoreService;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentOutboxService;
import com.example.BackendArchitectureLab.Service.Impl.CompensationExecutionService;
import com.example.BackendArchitectureLab.Service.Impl.CompensationPayloadService;
import com.example.BackendArchitectureLab.Service.Impl.CompensationStateService;
import com.example.BackendArchitectureLab.Service.Strategy.ProjectMemberSkillsRebindCompensationStrategy;
import com.example.BackendArchitectureLab.Timer.CompensationLeaseReclaimer;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.CompensationRestoreResultVo;
import com.example.BackendArchitectureLab.Event.CompensationAction;
import com.example.BackendArchitectureLab.Event.CompensationEvent;
import com.example.BackendArchitectureLab.Event.CompensationEventLogStatus;
import com.example.BackendArchitectureLab.Event.CompensationStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ActiveProfiles("test")
@SpringBootTest(
        webEnvironment = WebEnvironment.NONE,
        classes = CompensationRecoveryLoopIntegrationTest.CompensationTestApp.class,
        properties = {
                "app.init.enabled=false",
                "spring.autoconfigure.exclude="
                        + "org.redisson.spring.starter.RedissonAutoConfigurationV2,"
                        + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                        + "org.springframework.kafka.autoconfigure.KafkaAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration",
                "spring.cloud.service-registry.auto-registration.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false"
        })
class CompensationRecoveryLoopIntegrationTest {

    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = CompensationEventLog.class)
    @EnableJpaRepositories(basePackageClasses = CompensationEventLogRepository.class)
    @Import({CompensationEventLogDataAccessImpl.class,
            CompensationEventProcessor.class,
            CompensationLeaseReclaimer.class,
            CompensationPayloadService.class,
            CompensationStateService.class,
            CompensationExecutionService.class,
            ProjectMemberSkillsRebindCompensationStrategy.class,
            TransactionExecutor.class})
    static class CompensationTestApp {
    }

    @Autowired
    private CompensationEventLogRepository eventLogRepository;

    @Autowired
    private CompensationLeaseReclaimer compensationLeaseReclaimer;

    @Autowired
    private CompensationEventProcessor compensationEventProcessor;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ICompensationRestoreService compensationRestoreService;

    @MockBean
    private IOperationalIncidentOutboxService incidentOutboxService;

    @BeforeEach
    void cleanDatabase() {
        eventLogRepository.deleteAll();
    }

    @Test
    void failedEvent_shouldBeReclaimedAndRetriedToCompletion() throws Exception {
        CompensationEventLog processing = seedExpiredProcessingEvent();

        // 第一次回收：租約過期 PROCESSING 被接手，補償遭遇 transient failure → FAILED + nextAttemptAt
        doThrow(new RuntimeException("competency-service database temporarily unreachable"))
                .doReturn(new CompensationRestoreResultVo(true, "SUCCESS", UUID.randomUUID(), processing.getEventId()))
                .when(compensationRestoreService)
                .restoreMemberSkills(any(), any(), anyLong(), anyString(), anyLong(), any());

        compensationLeaseReclaimer.reclaimExpiredLeases();

        CompensationEventLog failed = eventLogRepository.findByEventId(processing.getEventId()).orElseThrow();
        assertEquals(CompensationEventLogStatus.FAILED, failed.getStatus());
        assertNotNull(failed.getNextAttemptAt(), "FAILED 事件應寫入 nextAttemptAt 供排程重新領取");
        assertEquals(2, failed.getAttemptCount(), "租約回收時嘗試次數應遞增");

        // 模擬退避時間流逝：將 nextAttemptAt 回推到過去，使事件達下次重試資格
        failed.setNextAttemptAt(new Date(System.currentTimeMillis() - 1_000L));
        eventLogRepository.save(failed);

        // 第二次回收：FAILED 且已達 nextAttemptAt → retryClaim CAS 重新領取 → 補償成功 → PROCESSED
        compensationLeaseReclaimer.reclaimExpiredLeases();

        CompensationEventLog processed = eventLogRepository.findByEventId(processing.getEventId()).orElseThrow();
        assertEquals(CompensationEventLogStatus.PROCESSED, processed.getStatus());
        assertNotNull(processed.getProcessedAt());
        assertEquals(3, processed.getAttemptCount(), "retryClaim 應再次遞增嘗試次數");
        verify(compensationRestoreService, times(2))
                .restoreMemberSkills(any(), any(), anyLong(), anyString(), anyLong(), any());
    }

    @Test
    void unexpiredProcessingLease_shouldNotBeReclaimed() throws Exception {
        CompensationEventLog processing = seedProcessingEvent(
                "owner-current", 1L, new Date(System.currentTimeMillis() + 600_000L));

        compensationLeaseReclaimer.reclaimExpiredLeases();

        CompensationEventLog after = eventLogRepository.findByEventId(processing.getEventId()).orElseThrow();
        assertEquals(CompensationEventLogStatus.PROCESSING, after.getStatus(),
                "租約未到期的 PROCESSING 不應被 reclaimer 回收");
        assertEquals(1, after.getAttemptCount(), "租約未到期不應遞增嘗試次數");
        assertEquals("owner-current", after.getOwnerId(), "租約未到期不應改寫 owner");
        verify(compensationRestoreService, never())
                .restoreMemberSkills(any(), any(), anyLong(), anyString(), anyLong(), any());
    }

    @Test
    void staleFencingToken_shouldBeRejectedByCas_andKeepNewerState() throws Exception {
        CompensationEventLog current = seedProcessingEvent(
                "owner-current", 3L, new Date(System.currentTimeMillis() - 60_000L));

        CompensationEventLog stale = new CompensationEventLog();
        stale.setEventId(current.getEventId());
        stale.setOwnerId("owner-stale");
        stale.setFencingVersion(1L);
        stale.setStatus(CompensationEventLogStatus.PROCESSING);
        stale.setPayload(current.getPayload());

        compensationEventProcessor.processReclaimed(stale);

        CompensationEventLog after = eventLogRepository.findByEventId(current.getEventId()).orElseThrow();
        assertEquals(CompensationEventLogStatus.PROCESSING, after.getStatus(),
                "stale token 的 markState CAS（owner+fencingVersion 不符）不應覆寫狀態");
        assertEquals(3L, after.getFencingVersion(), "stale token 不應改寫較新代數");
        assertEquals("owner-current", after.getOwnerId(), "stale token 不應改寫 owner");
        assertNull(after.getProcessedAt(), "stale token 標記被 CAS 拒後 processedAt 不應被寫入");
    }

    private CompensationEventLog seedExpiredProcessingEvent() throws Exception {
        return seedProcessingEvent("owner-" + UUID.randomUUID(), 1L,
                new Date(System.currentTimeMillis() - 60_000L));
    }

    private CompensationEventLog seedProcessingEvent(String ownerId, long fencingVersion, Date leaseUntil) throws Exception {
        CompensationEvent event = CompensationEvent.builder()
                .eventId(UUID.randomUUID())
                .eventVersion(1)
                .transactionId(UUID.randomUUID())
                .serviceName("competency-service")
                .action(CompensationAction.PROJECT_MEMBER_SKILLS_REBIND)
                .status(CompensationStatus.COMPENSATION_REQUIRED)
                .beforeState(Map.of(
                        "projectId", UUID.randomUUID().toString(),
                        "expectedVersion", 1L,
                        "bindings", List.of(Map.of(
                                "userId", UUID.randomUUID().toString(),
                                "skillId", UUID.randomUUID().toString(),
                                "levelId", UUID.randomUUID().toString()))))
                .timestamp(Instant.now())
                .build();

        CompensationEventLog log = new CompensationEventLog();
        log.setEventId(event.getEventId());
        log.setTransactionId(event.getTransactionId());
        log.setStatus(CompensationEventLogStatus.PROCESSING);
        log.setAttemptCount(1);
        log.setOwnerId(ownerId);
        log.setFencingVersion(fencingVersion);
        log.setReceivedAt(new Date(System.currentTimeMillis() - 600_000L));
        log.setProcessingAt(new Date(System.currentTimeMillis() - 600_000L));
        log.setLeaseUntil(leaseUntil);
        log.setPayload(objectMapper.writeValueAsString(event));
        return eventLogRepository.saveAndFlush(log);
    }
}
