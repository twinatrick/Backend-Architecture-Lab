package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Util.AiAttemptDeadlineContext;
import com.example.BackendArchitectureLab.Util.AiModelPool;
import com.example.BackendArchitectureLab.Util.JobPostingAiCodec;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Google Gemini REST API 職缺分析供應商實作。
 * 支援子模型池有序輪替、429 Retry-After 獨立冷卻與池層剩餘預算控管。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeminiService implements IAiService {

    public static final String DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models";
    public static final String DEFAULT_MODELS_CSV =
            "gemini-3.5-flash-lite,gemini-3.1-flash-lite,gemini-4-hydrogen,gemini-helium,"
                    + "gemini-3.8-flash,gemini-3.6-flash,gemini-3-flash-preview,gemini-2.5-flash-lite";

    private static final int MAX_FORMAT_RETRIES = 1;
    private static final Duration MIN_FORMAT_RETRY_BUDGET = Duration.ofSeconds(5);
    private static final Duration MIN_SUBMODEL_SWITCH_BUDGET = Duration.ofSeconds(3);
    private static final Duration DEFAULT_RATE_LIMIT_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration MIN_RATE_LIMIT_COOLDOWN = Duration.ofSeconds(5);
    private static final Duration MAX_RATE_LIMIT_COOLDOWN = Duration.ofMinutes(15);
    private static final Duration TRANSIENT_COOLDOWN = Duration.ofSeconds(15);

    private final RestTemplate restTemplate;
    private final Gson gson;

    @Autowired(required = false)
    private Clock aiPoolClock;

    @Value("${gemini.api.key:}")
    private String apiKey;

    @Value("${gemini.api.base-url:" + DEFAULT_BASE_URL + "}")
    private String baseUrl;

    @Value("${gemini.api.models:}")
    private String configuredModelsCsv;

    @Value("${gemini.api.model:gemini-3.5-flash-lite}")
    private String fallbackModel;

    @Value("${gemini.api.url:}")
    private String apiUrl;

    private final Object poolMonitor = new Object();
    private final List<String> dynamicModelOrder = new ArrayList<>();
    private final Map<String, Instant> modelCooldowns = new ConcurrentHashMap<>();
    private String initializedModelsKey;

    @Override
    public List<AiJobPostingVo> analyzeJobPostings(String companyName, String htmlContent) {
        if (apiKey == null || apiKey.isBlank()) {
            throw HttpClientErrorException.create(
                    HttpStatus.UNAUTHORIZED,
                    "Gemini API key not configured",
                    HttpHeaders.EMPTY,
                    new byte[0],
                    StandardCharsets.UTF_8);
        }

        String userPrompt = JobPostingAiCodec.buildUserPrompt(companyName, htmlContent);
        if (useLegacySingleEndpoint()) {
            return invokeSingleEndpoint(companyName, userPrompt, apiUrl + "?key=" + apiKey, null, extractModelFromUrl(apiUrl));
        }

        List<String> eligibleModels = snapshotEligibleModels();
        if (eligibleModels.isEmpty()) {
            throw buildAllModelsRateLimitedException();
        }

        RuntimeException lastError = null;
        for (int index = 0; index < eligibleModels.size(); index++) {
            if (index > 0 && !AiAttemptDeadlineContext.hasRemainingAtLeast(MIN_SUBMODEL_SWITCH_BUDGET)) {
                log.warn("Gemini 子模型池剩餘時間預算不足，停止切換後續子模型: company={}", companyName);
                break;
            }
            String modelName = eligibleModels.get(index);
            String endpointUrl = buildModelEndpointUrl(modelName);
            try {
                List<AiJobPostingVo> parsed = invokeSingleEndpoint(
                        companyName, userPrompt, endpointUrl, apiKey, modelName);
                if (!parsed.isEmpty()) {
                    promoteModel(modelName);
                    return parsed;
                }
                coolDownAndDemote(modelName, TRANSIENT_COOLDOWN);
            } catch (HttpStatusCodeException ex) {
                if (isAuthOrInvalidKeyFailure(ex)) {
                    throw ex;
                }
                lastError = ex;
                handleSubModelHttpFailure(modelName, companyName, ex);
            } catch (ResourceAccessException ex) {
                lastError = ex;
                log.warn("Gemini 子模型 {} 連線或讀取逾時，冷卻 {} 秒並切換下一模型: company={}",
                        modelName, TRANSIENT_COOLDOWN.toSeconds(), companyName);
                coolDownAndDemote(modelName, TRANSIENT_COOLDOWN);
            }
        }

        if (lastError != null) {
            throw lastError;
        }
        return List.of();
    }

    private List<AiJobPostingVo> invokeSingleEndpoint(
            String companyName,
            String userPrompt,
            String endpointUrl,
            String headerApiKey,
            String modelName) {
        String previousResponse = null;
        for (int attempt = 0; attempt <= MAX_FORMAT_RETRIES; attempt++) {
            if (attempt > 0 && !AiAttemptDeadlineContext.hasRemainingAtLeast(MIN_FORMAT_RETRY_BUDGET)) {
                log.warn("Gemini ({}) 剩餘時間預算不足，略過格式修正重試: company={}", modelName, companyName);
                break;
            }

            String requestBody = attempt == 0
                    ? buildRequestBody(userPrompt, modelName)
                    : buildRetryRequestBody(
                            userPrompt,
                            extractTextFromRawResponse(previousResponse),
                            JobPostingAiCodec.FORMAT_CORRECTION_PROMPT,
                            modelName);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            if (headerApiKey != null && !headerApiKey.isBlank()) {
                headers.set("x-goog-api-key", headerApiKey);
            }
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            log.info("呼叫 Gemini API ({}) 分析職缺: company={} (attempt {}/{})",
                    modelName, companyName, attempt + 1, MAX_FORMAT_RETRIES + 1);

            String response = restTemplate.postForObject(endpointUrl, request, String.class);
            if (response == null || response.isBlank()) {
                log.warn("Gemini API ({}) 回傳空白回應: company={}", modelName, companyName);
                return List.of();
            }

            previousResponse = response;
            List<AiJobPostingVo> result = parseResponse(response);
            if (JobPostingAiCodec.isValidJobList(result)) {
                return result;
            }
            log.warn("Gemini ({}) 回應格式不符 JSON 職缺陣列規範: company={} (attempt {})",
                    modelName, companyName, attempt + 1);
        }
        return List.of();
    }

    private boolean useLegacySingleEndpoint() {
        return (configuredModelsCsv == null || configuredModelsCsv.isBlank())
                && apiUrl != null
                && !apiUrl.isBlank();
    }

    private List<String> resolveConfiguredModels() {
        String source = (configuredModelsCsv != null && !configuredModelsCsv.isBlank())
                ? configuredModelsCsv
                : ((fallbackModel != null && !fallbackModel.isBlank()) ? fallbackModel : DEFAULT_MODELS_CSV);
        Set<String> deduplicated = new LinkedHashSet<>();
        for (String token : source.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                deduplicated.add(trimmed);
            }
        }
        return deduplicated.isEmpty() ? List.of("gemini-3.5-flash-lite") : List.copyOf(deduplicated);
    }

    private List<String> snapshotEligibleModels() {
        List<String> configured = resolveConfiguredModels();
        String key = String.join(",", configured);
        Instant now = currentClock().instant();
        synchronized (poolMonitor) {
            if (!key.equals(initializedModelsKey)) {
                dynamicModelOrder.clear();
                dynamicModelOrder.addAll(configured);
                modelCooldowns.keySet().retainAll(configured);
                initializedModelsKey = key;
            }
            List<String> eligible = new ArrayList<>(dynamicModelOrder.size());
            for (String model : dynamicModelOrder) {
                Instant until = modelCooldowns.get(model);
                if (until != null && now.isBefore(until)) {
                    continue;
                }
                if (until != null) {
                    modelCooldowns.remove(model, until);
                }
                eligible.add(model);
            }
            return eligible;
        }
    }

    private void promoteModel(String modelName) {
        modelCooldowns.remove(modelName);
        synchronized (poolMonitor) {
            if (dynamicModelOrder.remove(modelName)) {
                dynamicModelOrder.add(0, modelName);
            }
        }
    }

    private void coolDownAndDemote(String modelName, Duration cooldown) {
        if (cooldown != null && !cooldown.isZero() && !cooldown.isNegative()) {
            modelCooldowns.put(modelName, currentClock().instant().plus(cooldown));
        }
        synchronized (poolMonitor) {
            if (dynamicModelOrder.remove(modelName)) {
                dynamicModelOrder.add(modelName);
            }
        }
    }

    private void handleSubModelHttpFailure(String modelName, String companyName, HttpStatusCodeException ex) {
        int status = ex.getStatusCode().value();
        if (status == 429) {
            Duration cooldown = AiModelPool.parseRetryAfterCooldown(
                    ex.getResponseHeaders(),
                    currentClock(),
                    DEFAULT_RATE_LIMIT_COOLDOWN,
                    MIN_RATE_LIMIT_COOLDOWN,
                    MAX_RATE_LIMIT_COOLDOWN);
            log.warn("Gemini 子模型 {} 觸發 429 配額限制，冷卻 {} 秒並切換下一子模型: company={}",
                    modelName, cooldown.toSeconds(), companyName);
            coolDownAndDemote(modelName, cooldown);
            return;
        }
        log.warn("Gemini 子模型 {} 回應 HTTP {}，冷卻 {} 秒並切換下一子模型: company={}",
                modelName, status, TRANSIENT_COOLDOWN.toSeconds(), companyName);
        coolDownAndDemote(modelName, TRANSIENT_COOLDOWN);
    }

    private boolean isAuthOrInvalidKeyFailure(HttpStatusCodeException ex) {
        int status = ex.getStatusCode().value();
        if (status == 401 || status == 403) {
            return true;
        }
        if (status == 400) {
            String body = ex.getResponseBodyAsString();
            return body != null && body.contains("API_KEY_INVALID");
        }
        return false;
    }

    private HttpClientErrorException buildAllModelsRateLimitedException() {
        Instant now = currentClock().instant();
        Instant earliest = null;
        for (Instant until : modelCooldowns.values()) {
            if (until != null && until.isAfter(now) && (earliest == null || until.isBefore(earliest))) {
                earliest = until;
            }
        }
        long retryAfterSeconds = earliest != null
                ? Math.max(1L, Duration.between(now, earliest).toSeconds())
                : DEFAULT_RATE_LIMIT_COOLDOWN.toSeconds();
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        return HttpClientErrorException.create(
                HttpStatus.TOO_MANY_REQUESTS,
                "All configured Gemini sub-models are in cooldown",
                headers,
                new byte[0],
                StandardCharsets.UTF_8);
    }

    private String buildModelEndpointUrl(String modelName) {
        String effectiveBase = (baseUrl != null && !baseUrl.isBlank()) ? baseUrl.trim() : DEFAULT_BASE_URL;
        while (effectiveBase.endsWith("/")) {
            effectiveBase = effectiveBase.substring(0, effectiveBase.length() - 1);
        }
        return effectiveBase + "/" + modelName + ":generateContent";
    }

    private static String extractModelFromUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "gemini-pro";
        }
        int lastSlash = rawUrl.lastIndexOf('/');
        int colon = rawUrl.indexOf(':', Math.max(0, lastSlash));
        if (lastSlash >= 0 && colon > lastSlash + 1) {
            return rawUrl.substring(lastSlash + 1, colon);
        }
        return rawUrl;
    }

    private Clock currentClock() {
        return aiPoolClock != null ? aiPoolClock : Clock.systemUTC();
    }

    private String buildRequestBody(String prompt) {
        return buildRequestBody(prompt, extractModelFromUrl(apiUrl));
    }

    private String buildRequestBody(String prompt, String modelName) {
        JsonObject requestBody = new JsonObject();
        requestBody.add("system_instruction", buildPartsContainer(null, JobPostingAiCodec.SYSTEM_INSTRUCTION));

        JsonArray contents = new JsonArray();
        contents.add(buildPartsContainer("user", prompt));
        requestBody.add("contents", contents);
        requestBody.add("generationConfig", buildGenerationConfig(modelName));
        return gson.toJson(requestBody);
    }

    private String buildRetryRequestBody(String prompt, String modelResponse, String correction, String modelName) {
        JsonObject requestBody = new JsonObject();
        requestBody.add("system_instruction", buildPartsContainer(null, JobPostingAiCodec.SYSTEM_INSTRUCTION));

        JsonArray contents = new JsonArray();
        contents.add(buildPartsContainer("user", prompt));
        contents.add(buildPartsContainer("model", modelResponse));
        contents.add(buildPartsContainer("user", correction));
        requestBody.add("contents", contents);
        requestBody.add("generationConfig", buildGenerationConfig(modelName));
        return gson.toJson(requestBody);
    }

    private JsonObject buildPartsContainer(String role, String text) {
        JsonObject container = new JsonObject();
        if (role != null) {
            container.addProperty("role", role);
        }
        JsonArray parts = new JsonArray();
        JsonObject part = new JsonObject();
        part.addProperty("text", text);
        parts.add(part);
        container.add("parts", parts);
        return container;
    }

    private JsonObject buildGenerationConfig(String modelName) {
        JsonObject generationConfig = new JsonObject();
        if (!omitsFixedTemperature(modelName)) {
            generationConfig.addProperty("temperature", 0.1);
        }
        generationConfig.addProperty("maxOutputTokens", 8192);
        return generationConfig;
    }

    static boolean omitsFixedTemperature(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return false;
        }
        String normalized = modelName.trim().toLowerCase(Locale.ROOT);
        return normalized.contains("gemini-3")
                || normalized.contains("gemini-v3")
                || normalized.contains("gemini-4")
                || normalized.contains("gemini-helium")
                || normalized.contains("flash-latest");
    }

    private String extractTextFromRawResponse(String rawResponse) {
        try {
            JsonObject obj = gson.fromJson(rawResponse, JsonObject.class);
            JsonArray candidates = obj.getAsJsonArray("candidates");
            if (candidates != null && !candidates.isEmpty()) {
                JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
                if (content != null) {
                    JsonArray parts = content.getAsJsonArray("parts");
                    if (parts != null && !parts.isEmpty()) {
                        JsonElement text = parts.get(0).getAsJsonObject().get("text");
                        if (text != null && !text.isJsonNull()) {
                            return text.getAsString();
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to extract text from Gemini raw response");
        }
        return rawResponse;
    }

    private List<AiJobPostingVo> parseResponse(String response) {
        try {
            JsonObject responseObj = gson.fromJson(response, JsonObject.class);
            JsonArray candidates = responseObj.getAsJsonArray("candidates");
            if (candidates == null || candidates.isEmpty()) {
                log.warn("No candidates found in Gemini response");
                return List.of();
            }

            JsonObject firstCandidate = candidates.get(0).getAsJsonObject();
            JsonObject content = firstCandidate.getAsJsonObject("content");
            if (content == null) {
                return List.of();
            }
            JsonArray parts = content.getAsJsonArray("parts");
            if (parts == null || parts.isEmpty()) {
                log.warn("No parts found in Gemini response candidate");
                return List.of();
            }

            JsonElement textElement = parts.get(0).getAsJsonObject().get("text");
            if (textElement == null || textElement.isJsonNull()) {
                return List.of();
            }
            List<AiJobPostingVo> parsed = JobPostingAiCodec.parseJobArrayFromText(gson, textElement.getAsString());
            if (parsed.isEmpty()) {
                log.warn("No JSON array found in Gemini response text");
            }
            return parsed;
        } catch (Exception e) {
            log.error("Failed to parse Gemini response");
            return List.of();
        }
    }
}
