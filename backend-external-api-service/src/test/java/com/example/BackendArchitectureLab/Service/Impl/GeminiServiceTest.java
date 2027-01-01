package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.google.gson.Gson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class GeminiServiceTest {

    private GeminiService service;

    @BeforeEach
    void setUp() throws Exception {
        service = new GeminiService(new RestTemplate(), new Gson());
        setField(service, "apiKey", "gemini-test-key");
        setField(service, "apiUrl", "https://generativelanguage.googleapis.com/v1/models/gemini-pro:generateContent");
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> clazz = target.getClass();
        Field field = null;
        while (clazz != null && field == null) {
            try {
                field = clazz.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                clazz = clazz.getSuperclass();
            }
        }
        assertNotNull(field, "Field " + fieldName + " not found");
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object invokePrivate(Object target, String methodName, Class<?>[] paramTypes, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(methodName, paramTypes);
        method.setAccessible(true);
        return method.invoke(target, args);
    }

    private String buildGeminiApiResponse(String text) {
        String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"");
        return "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"" + escaped + "\"}]}}]}";
    }

    @Test
    @DisplayName("should implement IAiService")
    void implementsIAiService() {
        assertInstanceOf(IAiService.class, service);
    }

    @Test
    @DisplayName("buildRequestBody should generate Gemini-compatible request body and omit temperature on Gemini 3/4/Helium")
    void buildRequestBody() throws Exception {
        String body = (String) invokePrivate(service, "buildRequestBody", new Class<?>[]{String.class}, "test prompt");
        assertNotNull(body);
        assertTrue(body.contains("system_instruction"));
        assertTrue(body.contains("contents"));
        assertTrue(body.contains("\"role\":\"user\""));
        assertTrue(body.contains("test prompt"));
        assertTrue(body.contains("\"temperature\":0.1"));
        assertTrue(body.contains("\"maxOutputTokens\":8192"));

        String v4Body = (String) invokePrivate(
                service,
                "buildRequestBody",
                new Class<?>[]{String.class, String.class},
                "test prompt",
                "gemini-4-hydrogen");
        assertFalse(v4Body.contains("\"temperature\""));

        String heliumBody = (String) invokePrivate(
                service,
                "buildRequestBody",
                new Class<?>[]{String.class, String.class},
                "test prompt",
                "gemini-helium");
        assertFalse(heliumBody.contains("\"temperature\""));
    }

    @Test
    @DisplayName("parseResponse should extract valid job from candidates")
    void parseResponseValid() throws Exception {
        String content = "[{\"title\":\"Engineer\",\"description\":\"desc\"}]";
        String json = buildGeminiApiResponse(content);
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, json);
        assertEquals(1, result.size());
        assertEquals("Engineer", ((AiJobPostingVo) result.get(0)).getTitle());
    }

    @Test
    @DisplayName("parseResponse should return empty list for empty candidates")
    void parseResponseEmptyCandidates() throws Exception {
        String json = "{\"candidates\":[]}";
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, json);
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("parseResponse should return empty list for missing candidates")
    void parseResponseMissingCandidates() throws Exception {
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, "{}");
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("parseResponse should return empty list for no parts in content")
    void parseResponseNoParts() throws Exception {
        String json = "{\"candidates\":[{\"content\":{\"parts\":[]}}]}";
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, json);
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("parseResponse should return empty list when text has no JSON array")
    void parseResponseNoJsonArray() throws Exception {
        String json = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"plain text\"}]}}]}";
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, json);
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("parseResponse should return empty list for malformed JSON")
    void parseResponseMalformed() throws Exception {
        List<?> result = (List<?>) invokePrivate(service, "parseResponse", new Class<?>[]{String.class}, "bad json");
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("extractTextFromRawResponse should extract text from Gemini response")
    void extractTextFromRawResponse() throws Exception {
        String json = buildGeminiApiResponse("hello world");
        String text = (String) invokePrivate(service, "extractTextFromRawResponse", new Class<?>[]{String.class}, json);
        assertEquals("hello world", text);
    }

    @Test
    @DisplayName("extractTextFromRawResponse should return raw string when parsing fails")
    void extractTextFromRawResponseFallback() throws Exception {
        String text = (String) invokePrivate(service, "extractTextFromRawResponse", new Class<?>[]{String.class}, "not json");
        assertEquals("not json", text);
    }

    @Test
    @DisplayName("子模型池遇到 429 應依 Retry-After 冷卻並自動切換至下一可用模型且晉升成功模型")
    void subModelPoolRotatesOn429AndPromotesHealthyModel() throws Exception {
        RestTemplate mockRest = mock(RestTemplate.class);
        MutableClock fakeClock = new MutableClock(Instant.parse("2026-12-29T00:00:00Z"));
        GeminiService pooledService = new GeminiService(mockRest, new Gson());
        setField(pooledService, "aiPoolClock", fakeClock);
        setField(pooledService, "apiKey", "gem-secret-key");
        setField(pooledService, "baseUrl", "https://generativelanguage.googleapis.com/v1beta/models/");
        setField(pooledService, "configuredModelsCsv", "gemini-3.5-flash-lite,gemini-4-hydrogen,gemini-helium");

        String liteUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent";
        String hydrogenUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent";

        HttpHeaders rateLimitHeaders = new HttpHeaders();
        rateLimitHeaders.set(HttpHeaders.RETRY_AFTER, "120");
        HttpClientErrorException tooManyRequests = HttpClientErrorException.create(
                HttpStatus.TOO_MANY_REQUESTS,
                "Quota exceeded",
                rateLimitHeaders,
                new byte[0],
                StandardCharsets.UTF_8);

        String validJson = buildGeminiApiResponse("[{\"title\":\"Backend Engineer\",\"description\":\"Java 21\"}]");
        when(mockRest.postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class)))
                .thenThrow(tooManyRequests);
        when(mockRest.postForObject(eq(hydrogenUrl), any(HttpEntity.class), eq(String.class)))
                .thenReturn(validJson);

        List<AiJobPostingVo> firstCall = pooledService.analyzeJobPostings("Acme", "<html>jobs</html>");
        assertEquals(1, firstCall.size());
        assertEquals("Backend Engineer", firstCall.get(0).getTitle());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<HttpEntity<String>> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(mockRest, times(1)).postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class));
        verify(mockRest, times(1)).postForObject(eq(hydrogenUrl), entityCaptor.capture(), eq(String.class));
        assertEquals("gem-secret-key", entityCaptor.getValue().getHeaders().getFirst("x-goog-api-key"));
        assertFalse(entityCaptor.getValue().getBody().contains("\"temperature\""));

        // 第二次呼叫應直接使用已晉升之 gemini-4-hydrogen，不觸碰仍在冷卻中的 gemini-3.5-flash-lite
        List<AiJobPostingVo> secondCall = pooledService.analyzeJobPostings("Acme", "<html>jobs</html>");
        assertEquals(1, secondCall.size());
        verify(mockRest, times(1)).postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class));
        verify(mockRest, times(2)).postForObject(eq(hydrogenUrl), any(HttpEntity.class), eq(String.class));
    }

    @Test
    @DisplayName("金鑰無效 (401/403 或 400 API_KEY_INVALID) 應立即拋出而不浪費後續子模型請求")
    void invalidApiKeyFailsFastWithoutTryingRemainingSubModels() throws Exception {
        RestTemplate mockRest = mock(RestTemplate.class);
        GeminiService pooledService = new GeminiService(mockRest, new Gson());
        setField(pooledService, "apiKey", "bad-key");
        setField(pooledService, "baseUrl", "https://generativelanguage.googleapis.com/v1beta/models");
        setField(pooledService, "configuredModelsCsv", "gemini-3.5-flash-lite,gemini-4-hydrogen");

        String liteUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent";
        HttpClientErrorException invalidKeyEx = HttpClientErrorException.create(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                HttpHeaders.EMPTY,
                "{\"error\":{\"reason\":\"API_KEY_INVALID\"}}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        when(mockRest.postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class)))
                .thenThrow(invalidKeyEx);

        assertThrows(HttpClientErrorException.class,
                () -> pooledService.analyzeJobPostings("Acme", "<html>jobs</html>"));
        verify(mockRest, times(1)).postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class));
        verifyNoMoreInteractions(mockRest);
    }

    @Test
    @DisplayName("全部子模型均處於冷卻期時應回報帶最早剩餘 Retry-After 之 429，並在冷卻結束後恢復")
    void allSubModelsInCooldownThrows429WithEarliestRetryAfterAndRecoversAfterExpiry() throws Exception {
        RestTemplate mockRest = mock(RestTemplate.class);
        MutableClock fakeClock = new MutableClock(Instant.parse("2026-12-29T00:00:00Z"));
        GeminiService pooledService = new GeminiService(mockRest, new Gson());
        setField(pooledService, "aiPoolClock", fakeClock);
        setField(pooledService, "apiKey", "gem-secret-key");
        setField(pooledService, "baseUrl", "https://generativelanguage.googleapis.com/v1beta/models");
        setField(pooledService, "configuredModelsCsv", "gemini-3.5-flash-lite,gemini-helium");

        String liteUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent";
        String heliumUrl = "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent";

        HttpHeaders h90 = new HttpHeaders();
        h90.set(HttpHeaders.RETRY_AFTER, "90");
        HttpHeaders h30 = new HttpHeaders();
        h30.set(HttpHeaders.RETRY_AFTER, "30");

        when(mockRest.postForObject(eq(liteUrl), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "429", h90, new byte[0], StandardCharsets.UTF_8));
        when(mockRest.postForObject(eq(heliumUrl), any(HttpEntity.class), eq(String.class)))
                .thenThrow(HttpClientErrorException.create(
                        HttpStatus.TOO_MANY_REQUESTS, "429", h30, new byte[0], StandardCharsets.UTF_8))
                .thenReturn(buildGeminiApiResponse("[{\"title\":\"Recovered\",\"description\":\"OK\"}]"));

        assertThrows(HttpClientErrorException.class,
                () -> pooledService.analyzeJobPostings("Acme", "<html>jobs</html>"));

        fakeClock.advance(Duration.ofSeconds(10));
        HttpClientErrorException allCoolingEx = assertThrows(HttpClientErrorException.class,
                () -> pooledService.analyzeJobPostings("Acme", "<html>jobs</html>"));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, allCoolingEx.getStatusCode());
        assertEquals("20", allCoolingEx.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER));

        fakeClock.advance(Duration.ofSeconds(21));
        List<AiJobPostingVo> recovered = pooledService.analyzeJobPostings("Acme", "<html>jobs</html>");
        assertEquals(1, recovered.size());
        assertEquals("Recovered", recovered.get(0).getTitle());
    }

    private static final class MutableClock extends Clock {
        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        private void advance(Duration delta) {
            this.current = this.current.plus(delta);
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
