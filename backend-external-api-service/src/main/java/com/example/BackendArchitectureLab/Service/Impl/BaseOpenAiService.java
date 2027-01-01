package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Service.IAiService;
import com.example.BackendArchitectureLab.Util.AiAttemptDeadlineContext;
import com.example.BackendArchitectureLab.Util.JobPostingAiCodec;
import com.example.BackendArchitectureLab.Vo.AiJobPostingVo;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

@Slf4j
public abstract class BaseOpenAiService implements IAiService {

    protected static final int MAX_FORMAT_RETRIES = 1;
    private static final Duration MIN_FORMAT_RETRY_BUDGET = Duration.ofSeconds(5);

    protected abstract RestTemplate getRestTemplate();
    protected abstract Gson getGson();
    protected abstract String getApiKey();
    protected abstract String getApiUrl();
    protected abstract String getModelName();

    @Override
    public List<AiJobPostingVo> analyzeJobPostings(String companyName, String htmlContent) {
        String key = getApiKey();
        if (key == null || key.isBlank()) {
            throw HttpClientErrorException.create(
                    HttpStatus.UNAUTHORIZED,
                    getModelName() + " API key not configured",
                    HttpHeaders.EMPTY,
                    new byte[0],
                    StandardCharsets.UTF_8);
        }

        String userPrompt = JobPostingAiCodec.buildUserPrompt(companyName, htmlContent);
        String previousResponse = null;

        for (int attempt = 0; attempt <= MAX_FORMAT_RETRIES; attempt++) {
            if (attempt > 0 && !AiAttemptDeadlineContext.hasRemainingAtLeast(MIN_FORMAT_RETRY_BUDGET)) {
                log.warn("{} 剩餘時間預算不足，略過格式修正重試: company={}", getModelName(), companyName);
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
            headers.setBearerAuth(key);

            HttpEntity<String> request = new HttpEntity<>(requestBody, headers);
            log.info("呼叫 {} API 分析職缺: company={} (attempt {}/{})",
                    getModelName(), companyName, attempt + 1, MAX_FORMAT_RETRIES + 1);

            String response = executePost(request);
            if (response == null || response.isBlank()) {
                log.warn("{} 回傳空白回應: company={}", getModelName(), companyName);
                return List.of();
            }

            previousResponse = response;
            List<AiJobPostingVo> result = parseResponse(response);
            if (JobPostingAiCodec.isValidJobList(result)) {
                return result;
            }
            log.warn("{} 回應格式不符 JSON 職缺陣列規範: company={} (attempt {})",
                    getModelName(), companyName, attempt + 1);
        }
        return List.of();
    }

    private String executePost(HttpEntity<String> request) throws RestClientException {
        return getRestTemplate().postForObject(getApiUrl(), request, String.class);
    }

    protected String buildRequestBody(String prompt) {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", getModelName());

        JsonArray messages = new JsonArray();
        messages.add(buildMessage("system", JobPostingAiCodec.SYSTEM_INSTRUCTION));
        messages.add(buildMessage("user", prompt));

        requestBody.add("messages", messages);
        requestBody.addProperty("temperature", 0.1);
        requestBody.addProperty("max_tokens", 8192);
        return getGson().toJson(requestBody);
    }

    private String buildRetryRequestBody(String prompt, String modelResponse, String correction) {
        JsonObject requestBody = new JsonObject();
        requestBody.addProperty("model", getModelName());

        JsonArray messages = new JsonArray();
        messages.add(buildMessage("system", JobPostingAiCodec.SYSTEM_INSTRUCTION));
        messages.add(buildMessage("user", prompt));
        messages.add(buildMessage("assistant", modelResponse));
        messages.add(buildMessage("user", correction));

        requestBody.add("messages", messages);
        requestBody.addProperty("temperature", 0.1);
        requestBody.addProperty("max_tokens", 8192);
        return getGson().toJson(requestBody);
    }

    private JsonObject buildMessage(String role, String content) {
        JsonObject msg = new JsonObject();
        msg.addProperty("role", role);
        msg.addProperty("content", content);
        return msg;
    }

    private String extractTextFromRawResponse(String rawResponse) {
        try {
            JsonObject obj = getGson().fromJson(rawResponse, JsonObject.class);
            JsonArray choices = obj.getAsJsonArray("choices");
            if (choices != null && !choices.isEmpty()) {
                JsonObject message = choices.get(0).getAsJsonObject().getAsJsonObject("message");
                if (message != null) {
                    JsonElement content = message.get("content");
                    if (content != null && !content.isJsonNull()) {
                        return content.getAsString();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("無法從 {} 原始回應擷取文字內容", getModelName());
        }
        return rawResponse;
    }

    protected List<AiJobPostingVo> parseResponse(String response) {
        try {
            JsonObject responseObj = getGson().fromJson(response, JsonObject.class);
            JsonArray choices = responseObj.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) {
                log.warn("No choices found in {} response", getModelName());
                return List.of();
            }

            JsonObject firstChoice = choices.get(0).getAsJsonObject();
            JsonObject message = firstChoice.getAsJsonObject("message");
            if (message == null || message.get("content") == null || message.get("content").isJsonNull()) {
                log.warn("No message content found in {} response choice", getModelName());
                return List.of();
            }

            String text = message.get("content").getAsString();
            List<AiJobPostingVo> parsed = JobPostingAiCodec.parseJobArrayFromText(getGson(), text);
            if (parsed.isEmpty()) {
                log.warn("No JSON array found in {} response text", getModelName());
            }
            return parsed;
        } catch (Exception e) {
            log.error("Failed to parse {} response", getModelName());
            return List.of();
        }
    }
}
