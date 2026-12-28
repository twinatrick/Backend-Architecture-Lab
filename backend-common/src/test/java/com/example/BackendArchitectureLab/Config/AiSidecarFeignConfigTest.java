package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Exception.AppException;
import feign.Feign;
import feign.RequestLine;
import feign.Response;
import org.junit.jupiter.api.Test;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiSidecarFeignConfigTest {

    interface SidecarProbe {
        @RequestLine("POST /chat")
        String chat();
    }

    @Test
    void transportFailureReturnsUnavailableWithoutRetry() {
        AiSidecarFeignConfig configuration = new AiSidecarFeignConfig();
        AtomicInteger attempts = new AtomicInteger();
        SidecarProbe client = Feign.builder()
                .retryer(configuration.aiSidecarRetryer())
                .errorDecoder(configuration.aiSidecarErrorDecoder())
                .client((request, options) -> {
                    attempts.incrementAndGet();
                    throw new ConnectException("內部位址與連線診斷");
                })
                .target(SidecarProbe.class, "http://sidecar.invalid");

        AppException exception = assertThrows(AppException.class, client::chat);
        assertEquals(503, exception.getHttpStatus());
        assertEquals("AI_SIDECAR_UNAVAILABLE", exception.getErrorType());
        assertEquals("AI 側車暫時無法連線", exception.getMessage());
        assertEquals(1, attempts.get());
    }

    @Test
    void downstreamErrorsDoNotExposeBodyOrPassThroughClientStatus() {
        AiSidecarFeignConfig configuration = new AiSidecarFeignConfig();
        for (int status : new int[]{400, 401, 404, 422, 429, 500, 503}) {
            AtomicInteger attempts = new AtomicInteger();
            SidecarProbe client = Feign.builder()
                    .retryer(configuration.aiSidecarRetryer())
                    .errorDecoder(configuration.aiSidecarErrorDecoder())
                    .client((request, options) -> {
                        attempts.incrementAndGet();
                        return Response.builder().request(request).status(status)
                                .headers(Map.of()).reason("內部診斷")
                                .body("敏感下游內容", StandardCharsets.UTF_8).build();
                    })
                    .target(SidecarProbe.class, "http://sidecar.invalid");

            AppException exception = assertThrows(AppException.class, client::chat);
            assertEquals(502, exception.getHttpStatus());
            assertEquals("AI_SIDECAR_ERROR", exception.getErrorType());
            assertEquals("AI 側車回應異常", exception.getMessage());
            assertEquals(1, attempts.get());
        }
    }

    @Test
    void structuredSidecarErrorCodesMapToExplicitDomainStatusWithoutLeakingRawBody() {
        AiSidecarFeignConfig configuration = new AiSidecarFeignConfig();
        Map<String, int[]> expectedMappings = Map.of(
                "INVALID_AUDIO", new int[]{400},
                "STT_ENGINE_UNAVAILABLE", new int[]{503},
                "STT_QUEUE_FULL", new int[]{503},
                "STT_TIMEOUT", new int[]{504}
        );

        for (Map.Entry<String, int[]> entry : expectedMappings.entrySet()) {
            String headerCode = entry.getKey();
            int expectedHttp = entry.getValue()[0];
            Map<String, Collection<String>> headers = Map.of("X-Sidecar-Error-Code", List.of(headerCode));
            SidecarProbe client = Feign.builder()
                    .retryer(configuration.aiSidecarRetryer())
                    .errorDecoder(configuration.aiSidecarErrorDecoder())
                    .client((request, options) -> Response.builder()
                            .request(request)
                            .status(expectedHttp)
                            .headers(headers)
                            .reason("内部例外")
                            .body("不應外洩的 Python traceback", StandardCharsets.UTF_8)
                            .build())
                    .target(SidecarProbe.class, "http://sidecar.invalid");

            AppException exception = assertThrows(AppException.class, client::chat);
            assertEquals(expectedHttp, exception.getHttpStatus());
        }
    }
}
