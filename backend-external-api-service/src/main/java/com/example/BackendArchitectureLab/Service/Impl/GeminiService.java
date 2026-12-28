package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Util.AiAttemptDeadlineContext;
import com.example.BackendArchitectureLab.Util.JobPostingAiCodec;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/**
 * Google Gemini REST API 職缺分析供應商實作（共用 {@link JobPostingAiCodec} 提示詞與解析邏輯）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeminiService implements IAiService {

    private static final int MAX_FORMAT_RETRIES = 1;
    private static final Duration MIN_FORMAT_RETRY_BUDGET = Duration.ofSeconds(5);

    private final RestTemplate restTemplate;
    private final Gson gson;

    @Value("${gemini.api.key}")
    private String apiKey;

    @Value("${gemini.api.url}")
    private String apiUrl;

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
        String previousResponse = null;

        for (int attempt = 0; attempt <= MAX_FORMAT_RETRIES; attempt++) {
            if (attempt > 0 && !AiAttemptDeadlineContext.hasRemainingAtLeast(MIN_FORMAT_RETRY_BUDGET)) {
                log.warn("Gemini 剩餘時間預算不足，略過格式修正重試: company={}", companyName);
                break;
            }

            String requestBody = attempt == 0
                    ? buildRequestBody(userPrompt)
                    : buildRetryRequestBody(
                            userPrompt,
                            extractTextFromRawResponse(previousResponse),
                            JobPostingAiCodec.FORMAT_CORRECTION_PROMPT);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);

            String url = apiUrl + "?key=" + apiKey;
            log.info("呼叫 Gemini API 分析職缺: company={} (attempt {}/{})",
                    companyName, attempt + 1, MAX_FORMAT_RETRIES + 1);

            String response = restTemplate.postForObject(url, request, String.class);
            if (response == null || response.isBlank()) {
                log.warn("Gemini API 回傳空白回應: company={}", companyName);
                return List.of();
            }

            previousResponse = response;
            List<AiJobPostingVo> result = parseResponse(response);
            if (JobPostingAiCodec.isValidJobList(result)) {
                return result;
            }
            log.warn("Gemini 回應格式不符 JSON 職缺陣列規範: company={} (attempt {})",
                    companyName, attempt + 1);
        }
        return List.of();
    }

    private String buildRequestBody(String prompt) {
        JsonObject requestBody = new JsonObject();
        requestBody.add("system_instruction", buildPartsContainer(null, JobPostingAiCodec.SYSTEM_INSTRUCTION));

        JsonArray contents = new JsonArray();
        contents.add(buildPartsContainer("user", prompt));
        requestBody.add("contents", contents);
        requestBody.add("generationConfig", buildGenerationConfig());
        return gson.toJson(requestBody);
    }

    private String buildRetryRequestBody(String prompt, String modelResponse, String correction) {
        JsonObject requestBody = new JsonObject();
        requestBody.add("system_instruction", buildPartsContainer(null, JobPostingAiCodec.SYSTEM_INSTRUCTION));

        JsonArray contents = new JsonArray();
        contents.add(buildPartsContainer("user", prompt));
        contents.add(buildPartsContainer("model", modelResponse));
        contents.add(buildPartsContainer("user", correction));
        requestBody.add("contents", contents);
        requestBody.add("generationConfig", buildGenerationConfig());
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

    private JsonObject buildGenerationConfig() {
        JsonObject generationConfig = new JsonObject();
        generationConfig.addProperty("temperature", 0.1);
        generationConfig.addProperty("maxOutputTokens", 8192);
        return generationConfig;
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
