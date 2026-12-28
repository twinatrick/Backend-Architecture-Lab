package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Aop.PermissionCheck;
import com.example.BackendArchitectureLab.Config.ApiResolverWebMvcConfig;
import com.example.BackendArchitectureLab.Config.OperationalIncidentProperties;
import com.example.BackendArchitectureLab.Controller.OperationalIncidentController;
import com.example.BackendArchitectureLab.Controller.OperationalIncidentInternalController;
import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentDataAccess;
import com.example.BackendArchitectureLab.DataAccess.Impl.OperationalIncidentDataAccessImpl;
import com.example.BackendArchitectureLab.Dto.Query.OperationalIncidentSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.IncidentReportRequest;
import com.example.BackendArchitectureLab.Entity.OperationalIncident;
import com.example.BackendArchitectureLab.Entity.OperationalNotificationAttempt;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Repository.OperationalDeadLetterRecordRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentAuditLogRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentDedupRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentRepository;
import com.example.BackendArchitectureLab.Repository.OperationalIncidentSampleRepository;
import com.example.BackendArchitectureLab.Repository.OperationalNotificationAttemptRepository;
import com.example.BackendArchitectureLab.Security.IgnoreUrlsProvider;
import com.example.BackendArchitectureLab.Security.JwtAuthenticationToken;
import com.example.BackendArchitectureLab.Security.JwtSecurityConfig;
import com.example.BackendArchitectureLab.Aop.LocalPermissionValidator;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import com.example.BackendArchitectureLab.Util.OperationalDiscordClient;
import com.example.BackendArchitectureLab.Util.OperationalReporterTokenAuthenticator;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentDetailVo;
import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import com.example.BackendArchitectureLab.WebSocket.IncidentReactiveSink;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        OperationalIncidentDataAccessImpl.class,
        TransactionExecutor.class,
        IncidentReactiveSink.class
})
class OperationalIncidentInboxContractTest {

    private static final String COMPETENCY_TOKEN = "competency-high-entropy-reporter-secret-012345";
    private static final String EXTERNAL_TOKEN = "external-high-entropy-reporter-secret-678901";

    @Autowired
    private IOperationalIncidentDataAccess dataAccess;

    @Autowired
    private OperationalIncidentRepository incidentRepository;

    @Autowired
    private OperationalIncidentDedupRepository dedupRepository;

    @Autowired
    private OperationalIncidentSampleRepository sampleRepository;

    @Autowired
    private OperationalNotificationAttemptRepository attemptRepository;

    @Autowired
    private OperationalDeadLetterRecordRepository deadLetterRepository;

    @Autowired
    private OperationalIncidentAuditLogRepository auditLogRepository;

    @Autowired
    private TransactionExecutor transactionExecutor;

    @Autowired
    private IncidentReactiveSink incidentReactiveSink;

    private MutableClock mutableClock;
    private OperationalIncidentProperties properties;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        auditLogRepository.deleteAll();
        attemptRepository.deleteAll();
        sampleRepository.deleteAll();
        deadLetterRepository.deleteAll();
        dedupRepository.deleteAll();
        incidentRepository.deleteAll();

        mutableClock = new MutableClock(Instant.parse("2026-12-21T00:00:00Z"));
        objectMapper = new ObjectMapper();
        properties = new OperationalIncidentProperties();
        properties.setReporterTokens(Map.of(
                "competency-service", COMPETENCY_TOKEN,
                "external-api-service", EXTERNAL_TOKEN
        ));
        properties.setManagementBaseUrl("https://ops.example.internal/incidents");
        properties.setUnacknowledgedDigestIntervalMs(Duration.ofMinutes(30).toMillis());
        properties.setAcknowledgedDigestIntervalMs(Duration.ofHours(24).toMillis());
        properties.setCacheStatsWindowMs(Duration.ofMinutes(10).toMillis());
        properties.setCacheStatsNotifyThreshold(3);
        properties.setMaxSamplesPerIncident(3);
        properties.setNotificationMaxAttempts(3);
        properties.setNotificationBaseBackoffMs(10_000L);
    }

    @Test
    void inboxShouldDeduplicateGroupSeparateLifecycleThrottleDigestsAndMaskSecrets() throws Exception {
        List<String> discordBodies = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            discordBodies.add(new String(body, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();

        try {
            properties.setDiscordWebhookUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");
            OperationalIncidentService service = buildService();

            List<String> methodNames = Arrays.stream(OperationalIncidentController.class.getDeclaredMethods())
                    .map(Method::getName)
                    .toList();
            assertThat(methodNames).noneMatch(name ->
                    name.toLowerCase().contains("replay") || name.toLowerCase().contains("compensat"));

            UUID userA = UUID.randomUUID();
            UUID userB = UUID.randomUUID();
            IncidentReportRequest first = IncidentReportRequest.builder()
                    .sourceEventKey("comp-dead-1")
                    .incidentType("COMPENSATION_DEAD")
                    .errorCode("RESTORE_FAILED_" + userA)
                    .faultScope("compensation-events")
                    .summary("補償失敗 Authorization: Bearer secret-jwt-token-999")
                    .diagnosticSample("userId=" + userA + " password=super-secret-pass")
                    .occurredAt(Date.from(mutableClock.instant()))
                    .build();

            OperationalIncidentVo created = service.authenticateAndIngestReport(COMPETENCY_TOKEN, first);
            assertThat(created.getSourceService()).isEqualTo("competency-service");
            assertThat(created.getOccurrenceCount()).isEqualTo(1L);
            assertThat(created.getStatus()).isEqualTo("OPEN");
            assertThat(created.isAcknowledged()).isFalse();
            assertThat(created.isDiscordNotificationEnabled()).isTrue();
            assertThat(created.getGroupKey()).doesNotContain(userA.toString());

            // 相同來源事件重送冪等去重
            OperationalIncidentVo duplicate = service.authenticateAndIngestReport(COMPETENCY_TOKEN, first);
            assertThat(duplicate.getId()).isEqualTo(created.getId());
            assertThat(duplicate.getOccurrenceCount()).isEqualTo(1L);

            service.dispatchDueNotifications();
            assertThat(discordBodies).hasSize(1);
            assertThat(discordBodies.get(0))
                    .contains(created.getIncidentCode())
                    .contains("competency-service")
                    .contains("https://ops.example.internal/incidents/" + created.getId())
                    .doesNotContain("secret-jwt-token-999")
                    .doesNotContain("super-secret-pass");

            // 35 分鐘後無新增失敗，不重送摘要
            mutableClock.advance(Duration.ofMinutes(35));
            assertThat(service.dispatchDueNotifications()).isZero();
            assertThat(discordBodies).hasSize(1);

            // 不同 userId 的同類失敗歸入同一事件群組；已超過未確認 30 分鐘間隔且有新失敗 -> 發送摘要通知
            IncidentReportRequest second = IncidentReportRequest.builder()
                    .sourceEventKey("comp-dead-2")
                    .incidentType("COMPENSATION_DEAD")
                    .errorCode("RESTORE_FAILED_" + userB)
                    .faultScope("compensation-events")
                    .summary("第二次補償失敗")
                    .diagnosticSample("token=my-raw-api-token")
                    .build();
            mutableClock.advance(Duration.ofMinutes(5));
            OperationalIncidentVo aggregated = service.authenticateAndIngestReport(COMPETENCY_TOKEN, second);
            assertThat(aggregated.getId()).isEqualTo(created.getId());
            assertThat(aggregated.getOccurrenceCount()).isEqualTo(2L);
            service.dispatchDueNotifications();
            assertThat(discordBodies).hasSize(2);

            // 確認知悉 ≠ 已結案；確認後未滿 24 小時即使有新失敗也不再 30 分鐘重送
            OperationalIncidentVo acked = service.acknowledgeIncident(created.getId(), "ops-admin", "調查中");
            assertThat(acked.getStatus()).isEqualTo("OPEN");
            assertThat(acked.isAcknowledged()).isTrue();

            mutableClock.advance(Duration.ofHours(2));
            service.authenticateAndIngestReport(COMPETENCY_TOKEN, IncidentReportRequest.builder()
                    .sourceEventKey("comp-dead-3")
                    .incidentType("COMPENSATION_DEAD")
                    .errorCode("RESTORE_FAILED_" + UUID.randomUUID())
                    .faultScope("compensation-events")
                    .summary("第三次補償失敗")
                    .diagnosticSample("api_key=hidden-key-123")
                    .build());
            assertThat(service.dispatchDueNotifications()).isZero();
            assertThat(discordBodies).hasSize(2);

            mutableClock.advance(Duration.ofHours(23));
            service.authenticateAndIngestReport(COMPETENCY_TOKEN, IncidentReportRequest.builder()
                    .sourceEventKey("comp-dead-4")
                    .incidentType("COMPENSATION_DEAD")
                    .errorCode("RESTORE_FAILED_" + UUID.randomUUID())
                    .faultScope("compensation-events")
                    .summary("第四次補償失敗")
                    .diagnosticSample("fourth sample")
                    .build());
            service.dispatchDueNotifications();
            assertThat(discordBodies).hasSize(3);

            // 有界樣本上限（最多 3 筆）且機密已遮蔽
            OperationalIncidentDetailVo detail = service.getIncidentDetail(created.getId());
            assertThat(detail.getSamples()).hasSize(3);
            assertThat(detail.getSamples())
                    .noneMatch(sample -> sample.getSanitizedSample().contains("super-secret-pass")
                            || sample.getSanitizedSample().contains("my-raw-api-token")
                            || sample.getSanitizedSample().contains("hidden-key-123"));

            // 人工結案後：舊事件重送不重新開案，新來源失敗開啟 round 2 新事件
            OperationalIncidentVo resolved = service.resolveIncident(created.getId(), "ops-admin", "來源已手動修復");
            assertThat(resolved.getStatus()).isEqualTo("RESOLVED");

            OperationalIncidentVo oldRetry = service.authenticateAndIngestReport(COMPETENCY_TOKEN, first);
            assertThat(oldRetry.getId()).isEqualTo(created.getId());
            assertThat(oldRetry.getStatus()).isEqualTo("RESOLVED");

            OperationalIncidentVo reopenedRound = service.authenticateAndIngestReport(
                    COMPETENCY_TOKEN,
                    IncidentReportRequest.builder()
                            .sourceEventKey("comp-dead-5")
                            .incidentType("COMPENSATION_DEAD")
                            .errorCode("RESTORE_FAILED_" + UUID.randomUUID())
                            .faultScope("compensation-events")
                            .summary("結案後新失敗")
                            .build()
            );
            assertThat(reopenedRound.getId()).isNotEqualTo(created.getId());
            assertThat(reopenedRound.getRoundNumber()).isEqualTo(2);
            assertThat(reopenedRound.getStatus()).isEqualTo("OPEN");

            // 驗證 GET /incidents/stream 底層以不可變主鍵 id ASC 穩定分批輸出
            List<UUID> streamedIds = service.streamIncidents(1)
                    .filter(event -> "chunk".equals(event.event()) && event.data() != null)
                    .flatMapIterable(event -> event.data())
                    .map(OperationalIncidentVo::getId)
                    .collectList()
                    .block(Duration.ofSeconds(5));
            assertThat(streamedIds).hasSize(2);
            List<UUID> expectedIdAsc = new ArrayList<>(streamedIds);
            // SQL/H2 對 UUID 採無號十六進位位元組字典序升冪（Java UUID::compareTo 為有號 64-bit 比較）
            expectedIdAsc.sort(Comparator.comparing(UUID::toString));
            assertThat(streamedIds).containsExactlyElementsOf(expectedIdAsc);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void localDltConsumerShouldAckOnlyAfterPersistAndTierSocketSendVsCacheStats() {
        properties.setDiscordWebhookUrl("");
        OperationalIncidentService service = buildService();
        OperationalDltConsumerService dltConsumer = new OperationalDltConsumerService(service);

        byte[] poisonedBytes = "{broken-json-Bearer secret-999".getBytes(StandardCharsets.UTF_8);
        ConsumerRecord<byte[], byte[]> socketRecord = new ConsumerRecord<>(
                "socketSend.DLT", 0, 42L, "k".getBytes(StandardCharsets.UTF_8), poisonedBytes);
        Acknowledgment socketAck = mock(Acknowledgment.class);

        dltConsumer.consumeDeadLetter(socketRecord, socketAck);
        verify(socketAck, times(1)).acknowledge();

        PageResult<OperationalIncidentVo> socketPage = service.searchIncidents(new OperationalIncidentSearchQuery());
        assertThat(socketPage.getContent()).hasSize(1);
        OperationalIncidentVo socketIncident = socketPage.getContent().get(0);
        assertThat(socketIncident.isDiscordNotificationEnabled()).isFalse();

        // Discord 未啟用時應清楚標記 SKIPPED_DISABLED，不遞迴產生新維運事件
        service.dispatchDueNotifications();
        OperationalIncidentDetailVo socketDetail = service.getIncidentDetail(socketIncident.getId());
        assertThat(socketDetail.getDeadLetterRecords()).hasSize(1);
        assertThat(socketDetail.getNotificationAttempts()).hasSize(1);
        assertThat(socketDetail.getNotificationAttempts().get(0).getStatus()).isEqualTo("SKIPPED_DISABLED");
        assertThat(incidentRepository.count()).isEqualTo(1L);

        // cache-stats.DLT 零星失敗僅收件計數不安排外部通知；分窗達門檻 (3 次) 才安排通知
        for (long offset = 1L; offset <= 2L; offset++) {
            ConsumerRecord<byte[], byte[]> cacheRecord = new ConsumerRecord<>(
                    "cache-stats.DLT", 1, offset, null, "bad-cache-payload".getBytes(StandardCharsets.UTF_8));
            Acknowledgment ack = mock(Acknowledgment.class);
            dltConsumer.consumeDeadLetter(cacheRecord, ack);
            verify(ack, times(1)).acknowledge();
        }
        OperationalIncident cacheIncident = incidentRepository.findAll().stream()
                .filter(item -> "cache-stats".equals(item.getFaultScope()))
                .findFirst()
                .orElseThrow();
        assertThat(attemptRepository.findByIncidentIdOrderByCreatedAtDesc(
                cacheIncident.getId(), PageRequest.of(0, 10))).isEmpty();

        Acknowledgment thirdAck = mock(Acknowledgment.class);
        dltConsumer.consumeDeadLetter(
                new ConsumerRecord<>("cache-stats.DLT", 1, 3L, null, "bad-3".getBytes(StandardCharsets.UTF_8)),
                thirdAck);
        verify(thirdAck, times(1)).acknowledge();
        assertThat(attemptRepository.findByIncidentIdOrderByCreatedAtDesc(
                cacheIncident.getId(), PageRequest.of(0, 10))).hasSize(1);

        // 落庫失敗時絕不可 acknowledge offset (OPS-04)
        IOperationalIncidentService failingService = mock(IOperationalIncidentService.class);
        when(failingService.ingestLocalDeadLetter(any(), any(), eq(0), eq(99L), any(), any(), any()))
                .thenThrow(new IllegalStateException("DB unavailable"));
        OperationalDltConsumerService failingConsumer = new OperationalDltConsumerService(failingService);
        Acknowledgment unacked = mock(Acknowledgment.class);
        assertThatThrownBy(() -> failingConsumer.consumeDeadLetter(
                new ConsumerRecord<>("socketSend.DLT", 0, 99L, null, poisonedBytes), unacked))
                .isInstanceOf(IllegalStateException.class);
        verify(unacked, never()).acknowledge();
    }

    @Test
    void discordDeliveryShouldRespect429RetryAfterBackoffExhaustionManualResendAndRetention() throws Exception {
        AtomicInteger statusToReturn = new AtomicInteger(429);
        AtomicReference<String> retryAfterHeader = new AtomicReference<>("120");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/webhook", exchange -> {
            int code = statusToReturn.get();
            if (code == 429 && retryAfterHeader.get() != null) {
                exchange.getResponseHeaders().add("Retry-After", retryAfterHeader.get());
            }
            byte[] resp = code == 204 ? new byte[0] : "error".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(code, code == 204 ? -1 : resp.length);
            if (code != 204) {
                exchange.getResponseBody().write(resp);
            }
            exchange.close();
        });
        server.start();

        try {
            properties.setDiscordWebhookUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");
            properties.setNotificationMaxAttempts(2);
            properties.setMaxDltRecords(2);
            OperationalIncidentService service = buildService();

            OperationalIncidentVo incident = service.authenticateAndIngestReport(
                    EXTERNAL_TOKEN,
                    IncidentReportRequest.builder()
                            .sourceEventKey("meal-line-alert-1")
                            .incidentType("MEAL_LINE_NOTIFICATION_EXHAUSTED")
                            .errorCode("LINE_PUSH_EXHAUSTED")
                            .faultScope("line-push")
                            .summary("餐點通知耗盡")
                            .build()
            );

            // 第一次遇到 429 Retry-After: 120s -> 狀態 RETRY_SCHEDULED 且下次時間推進 120s
            Instant t0 = mutableClock.instant();
            service.dispatchDueNotifications();
            OperationalNotificationAttempt after429 = attemptRepository
                    .findByIncidentIdOrderByCreatedAtDesc(incident.getId(), PageRequest.of(0, 10)).get(0);
            assertThat(after429.getStatus()).isEqualTo("RETRY_SCHEDULED");
            assertThat(after429.getNextAttemptAt().toInstant()).isEqualTo(t0.plusSeconds(120));

            // 第二次遇到 503 達上限 -> EXHAUSTED，且不遞迴新增其他維運事件
            statusToReturn.set(503);
            mutableClock.advance(Duration.ofSeconds(121));
            service.dispatchDueNotifications();
            OperationalNotificationAttempt exhausted = attemptRepository
                    .findByIncidentIdOrderByCreatedAtDesc(incident.getId(), PageRequest.of(0, 10)).get(0);
            assertThat(exhausted.getStatus()).isEqualTo("EXHAUSTED");
            assertThat(incidentRepository.count()).isEqualTo(1L);

            // 管理端手動重送通知（僅重送通知，無業務重放）
            statusToReturn.set(204);
            service.resendNotification(incident.getId(), "ops-admin", "Webhook 恢復後手動補發通知");
            service.dispatchDueNotifications();
            OperationalIncidentDetailVo detail = service.getIncidentDetail(incident.getId());
            assertThat(detail.getNotificationAttempts().get(0).getStatus()).isEqualTo("SENT");
            assertThat(detail.getAuditLogs()).extracting(OperationalIncidentDetailVo.AuditLogVo::getAction)
                    .contains("RESEND_NOTIFICATION");

            // 驗證保留期清理：未結案事件跨 100 天仍保留；已結案滿 90 天清理且連帶清理 dedup；DLT 容量上限淘汰舊筆
            for (long offset = 1L; offset <= 3L; offset++) {
                service.ingestLocalDeadLetter("socketSend.DLT", "socketSend", 0, offset,
                        "DESERIALIZATION", "h", new byte[]{1, 2, 3});
            }
            service.resolveIncident(incident.getId(), "ops-admin", "結案");
            mutableClock.advance(Duration.ofDays(95));
            service.purgeExpiredRecords();

            assertThat(incidentRepository.findById(incident.getId())).isEmpty();
            // 未結案的 socketSend.DLT 事件仍保留，但超過 7 天 / 容量上限的原始死信紀錄已被清理
            assertThat(incidentRepository.count()).isEqualTo(1L);
            assertThat(deadLetterRepository.count()).isZero();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void endpointsShouldEnforceAdminJwtForConsoleAndHighEntropyTokenForInnerReport() {
        IOperationalIncidentService mockService = mock(IOperationalIncidentService.class);
        LocalPermissionValidator permissionValidator = mock(LocalPermissionValidator.class);

        OperationalIncidentVo fakeVo = OperationalIncidentVo.builder()
                .id(UUID.randomUUID())
                .incidentCode("INC-TEST-R1")
                .sourceService("competency-service")
                .status("OPEN")
                .build();
        when(mockService.searchIncidents(any())).thenReturn(
                PageResult.of(new PageImpl<>(List.of(fakeVo), PageRequest.of(0, 20), 1L)));
        when(mockService.authenticateAndIngestReport(eq(COMPETENCY_TOKEN), any())).thenReturn(fakeVo);
        when(mockService.authenticateAndIngestReport(eq("wrong-token"), any()))
                .thenThrow(new AppException(
                        "AUTH_ERROR", "無效的內部事件回報憑證", 401));
        when(permissionValidator.validate(eq("admin@example.com"), eq("Alert"), eq("OperationalIncident"), eq("View")))
                .thenReturn(true);
        when(permissionValidator.validate(eq("user@example.com"), eq("Alert"), eq("OperationalIncident"), eq("View")))
                .thenReturn(false);

        WebApplicationContextRunner runner = new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(SecurityMvcTestConfig.class)
                .withPropertyValues(
                        "spring.application.name=alert-service",
                        "jwt.secret.use=test-jwt-secret-key-for-incident-security-0123456789"
                )
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(IOperationalIncidentService.class, () -> mockService)
                .withBean(LocalPermissionValidator.class, () -> permissionValidator);

        runner.run(context -> {
            FilterChainProxy springSecurityFilterChain = context.getBean(FilterChainProxy.class);
            JwtAuthenticationToken jwtToken = context.getBean(JwtAuthenticationToken.class);
            MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context)
                    .addFilters(springSecurityFilterChain)
                    .build();

            String userJwt = jwtToken.generateJWT("user@example.com");
            String adminJwt = jwtToken.generateJWT("admin@example.com");

            // 管理端：無 JWT -> 401；無管理權限 -> 403；管理員 -> 200
            mockMvc.perform(post("/incidents/search")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post("/incidents/search")
                            .header("Authorization", "Bearer " + userJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/incidents/search")
                            .header("Authorization", "Bearer " + adminJwt)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1));

            // 內部回報端：免使用者 JWT，但錯誤憑證回 401、正確高熵憑證回 200
            String reportJson = """
                    {
                      "sourceEventKey": "evt-1",
                      "incidentType": "COMPENSATION_DEAD",
                      "errorCode": "ERR",
                      "faultScope": "compensation-events",
                      "summary": "補償耗盡"
                    }
                    """;
            mockMvc.perform(post("/incidents/inner/report")
                            .header("X-Incident-Reporter-Token", "wrong-token")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(reportJson))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post("/incidents/inner/report")
                            .header("X-Incident-Reporter-Token", COMPETENCY_TOKEN)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(reportJson))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value("INC-TEST-R1"));
        });
    }

    private OperationalIncidentService buildService() {
        OperationalDiscordClient discordClient = new OperationalDiscordClient(properties, objectMapper);
        OperationalReporterTokenAuthenticator authenticator = new OperationalReporterTokenAuthenticator(properties);
        return new OperationalIncidentService(
                dataAccess,
                properties,
                discordClient,
                incidentReactiveSink,
                authenticator,
                transactionExecutor,
                mutableClock
        );
    }

    @EnableWebMvc
    @EnableAspectJAutoProxy
    @Import({
            JwtSecurityConfig.class,
            IgnoreUrlsProvider.class,
            PermissionCheck.class,
            ApiResolverWebMvcConfig.class,
            GlobalExceptionHandler.class,
            OperationalIncidentController.class,
            OperationalIncidentInternalController.class
    })
    static class SecurityMvcTestConfig {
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
