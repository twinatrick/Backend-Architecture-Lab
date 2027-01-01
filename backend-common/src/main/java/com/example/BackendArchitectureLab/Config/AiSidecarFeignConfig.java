package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Exception.AppException;
import feign.Capability;
import feign.Client;
import feign.Request;
import feign.Response;
import feign.RetryableException;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 僅由側車 Feign 子容器載入，避免套用到其他服務。 */
public class AiSidecarFeignConfig {

    @Bean
    public Capability aiSidecarTimeoutCapability(
            @Value("${ai.py.chat.connect-timeout-ms:3000}") long chatConnectTimeoutMs,
            @Value("${ai.py.chat.read-timeout-ms:60000}") long chatReadTimeoutMs,
            @Value("${ai.py.speech.connect-timeout-ms:5000}") long speechConnectTimeoutMs,
            @Value("${ai.py.speech.read-timeout-ms:300000}") long speechReadTimeoutMs) {
        Request.Options chatOptions = new Request.Options(
                chatConnectTimeoutMs, TimeUnit.MILLISECONDS,
                chatReadTimeoutMs, TimeUnit.MILLISECONDS,
                true);
        Request.Options speechOptions = new Request.Options(
                speechConnectTimeoutMs, TimeUnit.MILLISECONDS,
                speechReadTimeoutMs, TimeUnit.MILLISECONDS,
                true);
        return new SidecarTimeoutCapability(chatOptions, speechOptions);
    }

    public static final class SidecarTimeoutCapability implements Capability {
        private final Request.Options chatOptions;
        private final Request.Options speechOptions;

        public SidecarTimeoutCapability(Request.Options chatOptions, Request.Options speechOptions) {
            this.chatOptions = chatOptions;
            this.speechOptions = speechOptions;
        }

        @Override
        public Client enrich(Client client) {
            return (request, options) -> {
                Request.Options effective = isChatEndpoint(request.url()) ? chatOptions : speechOptions;
                return client.execute(request, effective);
            };
        }
    }

    static boolean isChatEndpoint(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        try {
            String path = URI.create(rawUrl).getPath();
            return path != null && (path.equals("/chat") || path.endsWith("/chat"));
        } catch (IllegalArgumentException ex) {
            return rawUrl.endsWith("/chat") || rawUrl.contains("/chat?");
        }
    }

    @Bean
    public ErrorDecoder aiSidecarErrorDecoder() {
        return (methodKey, response) -> decodeSidecarError(response);
    }

    static AppException decodeSidecarError(Response response) {
        String sidecarCode = firstHeaderIgnoreCase(response == null ? null : response.headers(), "X-Sidecar-Error-Code");
        if (sidecarCode != null) {
            return switch (sidecarCode.trim().toUpperCase(Locale.ROOT)) {
                case "INVALID_AUDIO" -> new AppException("INVALID_AUDIO", "無效或損壞的音訊內容", 400);
                case "INVALID_STT_PROVIDER" -> new AppException("INVALID_STT_PROVIDER", "不支援的語音辨識引擎", 400);
                case "STT_ENGINE_UNAVAILABLE", "STT_ENGINE_FAILURE" -> new AppException(
                        "STT_PROVIDER_UNAVAILABLE", "語音辨識引擎暫時不可用", 503);
                case "STT_QUEUE_FULL" -> new AppException(
                        "AI_SIDECAR_BUSY", "語音辨識服務繁忙，請稍後再試", 503);
                case "STT_TIMEOUT" -> new AppException(
                        "AI_SIDECAR_TIMEOUT", "語音辨識處理逾時", 504);
                default -> new AppException("AI_SIDECAR_ERROR", "AI 側車回應異常", 502);
            };
        }
        return new AppException("AI_SIDECAR_ERROR", "AI 側車回應異常", 502);
    }

    private static String firstHeaderIgnoreCase(Map<String, Collection<String>> headers, String targetName) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, Collection<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(targetName)) {
                Collection<String> values = entry.getValue();
                if (values != null) {
                    for (String value : values) {
                        if (value != null && !value.isBlank()) {
                            return value;
                        }
                    }
                }
            }
        }
        return null;
    }

    @Bean
    public Retryer aiSidecarRetryer() {
        return new SidecarRetryer();
    }

    /** 不自動重送可能已執行的推論，並將傳輸失敗轉成明確依賴錯誤。 */
    private static final class SidecarRetryer implements Retryer {
        @Override
        public void continueOrPropagate(RetryableException exception) {
            throw new AppException("AI_SIDECAR_UNAVAILABLE", "AI 側車暫時無法連線", 503);
        }

        @Override
        public Retryer clone() {
            return new SidecarRetryer();
        }
    }
}
