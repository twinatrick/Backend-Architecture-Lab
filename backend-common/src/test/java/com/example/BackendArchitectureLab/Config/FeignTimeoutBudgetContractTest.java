package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import com.example.BackendArchitectureLab.Dto.Request.TtsRequest;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Feign.ExternalApiServiceFeignClient;
import com.example.BackendArchitectureLab.Feign.PermissionCheckFeignClient;
import com.example.BackendArchitectureLab.Feign.UserServiceFeignClient;
import feign.Client;
import feign.Request;
import feign.Response;
import feign.RetryableException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Configuration;

import java.net.ConnectException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FeignTimeoutBudgetContractTest {

    @Test
    void feignClientsApplyTieredConnectAndReadTimeoutsAndDisableDangerousRetries() {
        RecordingFailingClient recordingClient = new RecordingFailingClient();

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        HttpMessageConvertersAutoConfiguration.class,
                        FeignAutoConfiguration.class))
                .withUserConfiguration(FeignConfig.class, TestClientsConfiguration.class)
                .withBean(Client.class, () -> recordingClient)
                .withPropertyValues(
                        "spring.cloud.openfeign.client.config.permissionCheckClient.url=http://iam.invalid",
                        "spring.cloud.openfeign.client.config.iam-service.url=http://iam.invalid",
                        "spring.cloud.openfeign.client.config.external-api-service.url=http://external.invalid",
                        "ai.py.service.url=http://sidecar.invalid")
                .run(context -> {
                    PermissionCheckFeignClient permissionClient = context.getBean(PermissionCheckFeignClient.class);
                    UserServiceFeignClient userClient = context.getBean(UserServiceFeignClient.class);
                    ExternalApiServiceFeignClient cloudAiClient = context.getBean(ExternalApiServiceFeignClient.class);
                    AiPyServiceFeignClient sidecarClient = context.getBean(AiPyServiceFeignClient.class);

                    assertThatThrownBy(() -> permissionClient.validatePermission("user@example.com", "Iam", "User", "View"))
                            .isInstanceOf(RetryableException.class);
                    assertThatThrownBy(() -> userClient.existsUserById(UUID.randomUUID()))
                            .isInstanceOf(RetryableException.class);
                    assertThatThrownBy(() -> cloudAiClient.analyzeJobPostings("Acme", "<html/>"))
                            .isInstanceOf(RetryableException.class);
                    assertThatThrownBy(() -> sidecarClient.chat(
                            new ChatRequest(List.of(Map.of("role", "user", "content", "hi")), 0.5, false)))
                            .isInstanceOf(AppException.class)
                            .satisfies(ex -> {
                                AppException appEx = (AppException) ex;
                                assertThat(appEx.getHttpStatus()).isEqualTo(503);
                                assertThat(appEx.getErrorType()).isEqualTo("AI_SIDECAR_UNAVAILABLE");
                            });
                    assertThatThrownBy(() -> sidecarClient.synthesize(
                            TtsRequest.builder().text("你好").language("zh").build()))
                            .isInstanceOf(AppException.class);

                    // 1. 權限熱路徑：1s connect / 3s read，且單次失敗不重試
                    Request.Options permOpts = recordingClient.optionsByPath.get("/role/inner/validate");
                    assertThat(permOpts.connectTimeoutMillis()).isEqualTo(1000);
                    assertThat(permOpts.readTimeoutMillis()).isEqualTo(3000);
                    assertThat(recordingClient.callsByPath.get("/role/inner/validate").get()).isEqualTo(1);

                    // 2. 一般跨服務 Feign 預設：2s connect / 8s read（< Gateway 10s 斷路器）
                    String userPath = recordingClient.optionsByPath.keySet().stream()
                            .filter(path -> path.startsWith("/users/inner/exists/"))
                            .findFirst().orElseThrow();
                    Request.Options defaultOpts = recordingClient.optionsByPath.get(userPath);
                    assertThat(defaultOpts.connectTimeoutMillis()).isEqualTo(2000);
                    assertThat(defaultOpts.readTimeoutMillis()).isEqualTo(8000);

                    // 3. 雲端模型池 Feign：3s connect / 165s read（> 150s 模型池、< 180s Gateway），且不自動重試
                    Request.Options cloudOpts = recordingClient.optionsByPath.get("/ai/inner/analyze-jobs");
                    assertThat(cloudOpts.connectTimeoutMillis()).isEqualTo(3000);
                    assertThat(cloudOpts.readTimeoutMillis()).isEqualTo(165000);
                    assertThat(recordingClient.callsByPath.get("/ai/inner/analyze-jobs").get()).isEqualTo(1);

                    // 4. 側車同步對話 vs 語音推論差異化預算：/chat 3s/60s（< Gateway 70s），/tts 5s/300s（< Gateway 310s）
                    Request.Options chatOpts = recordingClient.optionsByPath.get("/chat");
                    assertThat(chatOpts.connectTimeoutMillis()).isEqualTo(3000);
                    assertThat(chatOpts.readTimeoutMillis()).isEqualTo(60000);
                    assertThat(recordingClient.callsByPath.get("/chat").get()).isEqualTo(1);

                    Request.Options speechOpts = recordingClient.optionsByPath.get("/tts");
                    assertThat(speechOpts.connectTimeoutMillis()).isEqualTo(5000);
                    assertThat(speechOpts.readTimeoutMillis()).isEqualTo(300000);
                    assertThat(recordingClient.callsByPath.get("/tts").get()).isEqualTo(1);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableFeignClients(clients = {
            PermissionCheckFeignClient.class,
            UserServiceFeignClient.class,
            ExternalApiServiceFeignClient.class,
            AiPyServiceFeignClient.class
    })
    static class TestClientsConfiguration {
    }

    static class RecordingFailingClient implements Client {
        private final Map<String, Request.Options> optionsByPath = new ConcurrentHashMap<>();
        private final Map<String, AtomicInteger> callsByPath = new ConcurrentHashMap<>();

        @Override
        public Response execute(Request request, Request.Options options) throws ConnectException {
            String path = URI.create(request.url()).getPath();
            optionsByPath.put(path, options);
            callsByPath.computeIfAbsent(path, ignored -> new AtomicInteger()).incrementAndGet();
            throw new ConnectException("Connection refused");
        }
    }
}
