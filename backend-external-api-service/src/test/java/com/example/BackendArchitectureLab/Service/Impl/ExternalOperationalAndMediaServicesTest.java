package com.example.BackendArchitectureLab.Service.Impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.BackendArchitectureLab.DataAccess.IApiUsageLogDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IOperationalIncidentOutboxDataAccess;
import com.example.BackendArchitectureLab.DataAccess.IVoiceDiaryDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import com.example.BackendArchitectureLab.Entity.OperationalIncidentOutbox;
import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Mapper.ApiUsageLogMapper;
import com.example.BackendArchitectureLab.Mapper.VoiceDiaryMapper;
import com.example.BackendArchitectureLab.Service.IUsageTrackService;
import com.example.BackendArchitectureLab.Util.AiAttemptDeadlineContext;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient;
import com.example.BackendArchitectureLab.Util.OperationalIncidentReporterClient.DeliveryOutcome;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageLogVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageSummaryVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Dto.Request.TtsRequest;
import com.example.BackendArchitectureLab.Vo.TtsResponseVo;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import com.google.gson.Gson;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

class ExternalOperationalAndMediaServicesTest {

    @Test
    void ttsServiceSynthesizesFiltersActionMarkersAndGeneratesPresignedUrl() throws Exception {
        AiPyServiceFeignClient feignClient = mock(AiPyServiceFeignClient.class);
        MinioClient minioClient = mock(MinioClient.class);
        IUsageTrackService usageTrackService = mock(IUsageTrackService.class);

        TtsResponseVo responseVo = new TtsResponseVo();
        responseVo.setAudioUrl("tts/sample.m4a");
        when(feignClient.synthesize(any(TtsRequest.class))).thenReturn(responseVo);
        when(minioClient.getPresignedObjectUrl(any(GetPresignedObjectUrlArgs.class)))
                .thenReturn("https://minio.local/presigned/sample.m4a");

        TtsService ttsService = new TtsService(feignClient, usageTrackService, minioClient);
        ReflectionTestUtils.setField(ttsService, "bucket", "test-bucket");

        TtsResponseVo result = ttsService.synthesize("你好（微笑）*揮手*世界", "zh");
        assertNotNull(result);
        assertEquals("tts/sample.m4a", result.getAudioUrl());
        verify(usageTrackService).track(eq("tts"), anyString(), anyString(), anyLong());

        String presigned = ttsService.getPresignedUrl("tts/sample.m4a");
        assertEquals("https://minio.local/presigned/sample.m4a", presigned);

        String filtered = TtsService.filterActionsForTts("早安(笑)（點頭）*拍肩*今天好嗎");
        assertEquals("早安今天好嗎", filtered);
    }

    @Test
    void voiceDiaryAndApiUsageLogServicesExecuteBoundedQueriesStreamAndDbAggregation() {
        IVoiceDiaryDataAccess diaryDataAccess = mock(IVoiceDiaryDataAccess.class);
        VoiceDiaryMapper diaryMapper = mock(VoiceDiaryMapper.class);
        TransactionExecutor tx = mock(TransactionExecutor.class);
        when(tx.executeReadOnly(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        when(tx.executeWritable(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        VoiceDiary diary = new VoiceDiary();
        diary.setId(UUID.randomUUID());
        diary.setUserId("user-1");
        diary.setTranscript("測試內容");

        VoiceDiaryVo diaryVo = new VoiceDiaryVo();
        diaryVo.setId(diary.getId());
        diaryVo.setUserId("user-1");
        diaryVo.setContent("測試內容");

        when(diaryDataAccess.searchByUserId(eq("user-1"), any()))
                .thenReturn(new PageImpl<>(List.of(diary), PageRequest.of(0, 10), 1));
        when(diaryDataAccess.findByUserIdPaged(eq("user-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(diary), PageRequest.of(0, 20), 1));
        when(diaryMapper.toVo(diary)).thenReturn(diaryVo);

        VoiceDiaryService diaryService = new VoiceDiaryService(diaryDataAccess, diaryMapper, tx);

        VoiceDiarySearchQuery diaryQuery = new VoiceDiarySearchQuery();
        diaryQuery.setPage(1);
        diaryQuery.setSize(10);
        PageResult<VoiceDiaryVo> page = diaryService.searchByUserId("user-1", diaryQuery);
        assertEquals(1, page.getContent().size());

        List<ServerSentEvent<List<VoiceDiaryVo>>> diaryEvents =
                diaryService.streamByUserIdChunked("user-1", 20).collectList().block();
        assertNotNull(diaryEvents);
        assertEquals(2, diaryEvents.size());

        IApiUsageLogDataAccess usageDataAccess = mock(IApiUsageLogDataAccess.class);
        ApiUsageLogMapper usageMapper = mock(ApiUsageLogMapper.class);
        ApiUsageLog logEntity = new ApiUsageLog();
        ApiUsageLogVo logVo = new ApiUsageLogVo();
        when(usageDataAccess.search(any()))
                .thenReturn(new PageImpl<>(List.of(logEntity), PageRequest.of(0, 10), 1));
        when(usageDataAccess.findAllPaged(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(logEntity), PageRequest.of(0, 20), 1));
        when(usageMapper.toVo(logEntity)).thenReturn(logVo);
        when(usageDataAccess.countInRange(any(), any(), eq("TTS"))).thenReturn(12L);
        when(usageDataAccess.sumEstimatedCostInRange(any(), any(), eq("TTS")))
                .thenReturn(new BigDecimal("1.25"));
        when(usageDataAccess.sumInputAmountInRange(any(), any(), eq("TTS"))).thenReturn(600L);

        ApiUsageLogService usageService = new ApiUsageLogService(usageDataAccess, usageMapper, tx);
        ApiUsageSearchQuery usageQuery = new ApiUsageSearchQuery();
        usageQuery.setPage(1);
        usageQuery.setSize(10);
        PageResult<ApiUsageLogVo> usagePage = usageService.searchUsageLogs(usageQuery);
        assertEquals(1, usagePage.getContent().size());

        List<ServerSentEvent<List<ApiUsageLogVo>>> usageEvents =
                usageService.streamUsageLogsChunked(20).collectList().block();
        assertNotNull(usageEvents);
        assertEquals(2, usageEvents.size());

        Date now = new Date();
        ApiUsageSummaryVo summary = usageService.getSummary(now, now, "TTS");
        assertEquals(12L, summary.getTotalCalls());
        assertEquals(new BigDecimal("1.25"), summary.getTotalCost());
        assertEquals(600L, summary.getTotalInput());
    }

    @Test
    void externalOperationalIncidentOutboxServiceHandlesRetryPermanentFailureDeliveryAndPurge() {
        IOperationalIncidentOutboxDataAccess dataAccess = mock(IOperationalIncidentOutboxDataAccess.class);
        OperationalIncidentReporterClient reporterClient = mock(OperationalIncidentReporterClient.class);
        TransactionExecutor tx = mock(TransactionExecutor.class);
        when(tx.executeWritable(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        doAnswer(inv -> {
            ((Runnable) inv.getArgument(0)).run();
            return null;
        }).when(tx).runWritable(any());

        Clock clock = Clock.fixed(Instant.parse("2026-12-21T12:00:00Z"), ZoneOffset.UTC);
        OperationalIncidentOutboxService outboxService =
                new OperationalIncidentOutboxService(dataAccess, reporterClient, tx, clock);

        UUID id1 = UUID.randomUUID();
        OperationalIncidentOutbox item1 = new OperationalIncidentOutbox();
        item1.setId(id1);
        item1.setSourceEventId("meal-line-alert:1");
        item1.setIncidentType("MEAL_LINE_NOTIFICATION_EXHAUSTED");
        item1.setErrorCode("LINE_PUSH_EXHAUSTED");
        item1.setFaultScope("line-push");
        item1.setSummary("LINE 推播重試耗盡");
        item1.setDiagnosticSample("status=503");
        item1.setOccurredAt(Date.from(clock.instant()));
        item1.setStatus("PENDING");
        item1.setAttemptCount(0);
        item1.setNextAttemptAt(Date.from(clock.instant()));

        when(reporterClient.isConfigured()).thenReturn(true);
        when(dataAccess.findClaimable(any(Date.class), any(Pageable.class))).thenReturn(List.of(item1));
        when(dataAccess.findById(id1)).thenReturn(Optional.of(item1));
        when(dataAccess.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(reporterClient.isConfigured()).thenReturn(true);
        when(reporterClient.report(any())).thenReturn(DeliveryOutcome.retryable("HTTP 503", 15L));
        outboxService.dispatchPendingOutbox();
        assertEquals("FAILED", item1.getStatus());
        assertEquals(1, item1.getAttemptCount());

        when(reporterClient.report(any())).thenReturn(DeliveryOutcome.permanent("HTTP 403"));
        outboxService.dispatchPendingOutbox();
        assertEquals("AUTH_BLOCKED", item1.getStatus());

        item1.setStatus("PENDING");
        when(reporterClient.report(any())).thenReturn(DeliveryOutcome.delivered());
        outboxService.dispatchPendingOutbox();
        assertEquals("REPORTED", item1.getStatus());

        when(dataAccess.purgeReportedBefore(any(), eq(20))).thenReturn(3);
        assertEquals(3, outboxService.purgeReportedOutbox());
    }

    @Test
    void openAiAndGeminiFormatRetryBudgetAndMissingKeyContracts() {
        Gson gson = new Gson();
        RestTemplate restTemplate = mock(RestTemplate.class);

        GroqService missingKeyGroq = new GroqService(restTemplate, gson);
        ReflectionTestUtils.setField(missingKeyGroq, "apiKey", " ");
        ReflectionTestUtils.setField(missingKeyGroq, "apiUrl", "https://groq.invalid/v1");
        ReflectionTestUtils.setField(missingKeyGroq, "model", "llama3");
        assertThrows(HttpClientErrorException.class,
                () -> missingKeyGroq.analyzeJobPostings("Acme", "<html>jobs</html>"));

        GeminiService missingKeyGemini = new GeminiService(restTemplate, gson);
        ReflectionTestUtils.setField(missingKeyGemini, "apiKey", "");
        ReflectionTestUtils.setField(missingKeyGemini, "apiUrl", "https://gemini.invalid/v1");
        assertThrows(HttpClientErrorException.class,
                () -> missingKeyGemini.analyzeJobPostings("Acme", "<html>jobs</html>"));

        // OpenAI 相容格式：首次回非陣列觸發格式修正重試，第二次回合法 JSON 職缺陣列
        GroqService groq = new GroqService(restTemplate, gson);
        ReflectionTestUtils.setField(groq, "apiKey", "sk-test");
        ReflectionTestUtils.setField(groq, "apiUrl", "https://groq.invalid/v1");
        ReflectionTestUtils.setField(groq, "model", "llama3");
        String malformedOpenAi = "{\"choices\":[{\"message\":{\"content\":\"not json\"}}]}";
        String validOpenAi = "{\"choices\":[{\"message\":{\"content\":\"```json\\n"
                + "[{\\\"title\\\":\\\"Java Engineer\\\",\\\"url\\\":\\\"https://a.com/1\\\","
                + "\\\"description\\\":\\\"desc\\\"}]\\n```\"}}]}";
        when(restTemplate.postForObject(eq("https://groq.invalid/v1"), any(), eq(String.class)))
                .thenReturn(malformedOpenAi, validOpenAi);

        List<AiJobPostingVo> groqResult = groq.analyzeJobPostings("Acme", "<html>jobs</html>");
        assertEquals(1, groqResult.size());
        assertEquals("Java Engineer", groqResult.get(0).getTitle());

        // 剩餘時間預算不足 (< 5s) 時不發起第二次格式修正重試
        RestTemplate budgetRest = mock(RestTemplate.class);
        when(budgetRest.postForObject(eq("https://groq.invalid/v1"), any(), eq(String.class)))
                .thenReturn(malformedOpenAi);
        GroqService tightGroq = new GroqService(budgetRest, gson);
        ReflectionTestUtils.setField(tightGroq, "apiKey", "sk-test");
        ReflectionTestUtils.setField(tightGroq, "apiUrl", "https://groq.invalid/v1");
        ReflectionTestUtils.setField(tightGroq, "model", "llama3");

        Instant now = Instant.parse("2026-12-22T00:00:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
        List<AiJobPostingVo> tightResult = AiAttemptDeadlineContext.executeWithDeadline(
                now.plusSeconds(2), fixedClock,
                () -> tightGroq.analyzeJobPostings("Acme", "<html>jobs</html>"));
        assertTrue(tightResult.isEmpty());
        verify(budgetRest, times(1)).postForObject(eq("https://groq.invalid/v1"), any(), eq(String.class));

        // Gemini：首次回非陣列觸發格式修正重試，第二次回合法 JSON 職缺陣列
        RestTemplate geminiRest = mock(RestTemplate.class);
        String malformedGemini = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"oops\"}]}}]}";
        String validGemini = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + "\"[{\\\"title\\\":\\\"Backend Lead\\\",\\\"url\\\":\\\"https://b.com/2\\\","
                + "\\\"description\\\":\\\"lead\\\"}]\"}]}}]}";
        when(geminiRest.postForObject(eq("https://gemini.invalid/v1?key=gem-key"), any(), eq(String.class)))
                .thenReturn(malformedGemini, validGemini);
        GeminiService gemini = new GeminiService(geminiRest, gson);
        ReflectionTestUtils.setField(gemini, "apiKey", "gem-key");
        ReflectionTestUtils.setField(gemini, "apiUrl", "https://gemini.invalid/v1");

        List<AiJobPostingVo> geminiResult = gemini.analyzeJobPostings("Acme", "<html>jobs</html>");
        assertEquals(1, geminiResult.size());
        assertEquals("Backend Lead", geminiResult.get(0).getTitle());
    }
}
