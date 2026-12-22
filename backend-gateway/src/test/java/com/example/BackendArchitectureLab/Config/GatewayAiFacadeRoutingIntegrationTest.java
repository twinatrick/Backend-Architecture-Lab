package com.example.BackendArchitectureLab.Config;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真實 Netty Spring Cloud Gateway HTTP 端對端路由與認證轉發整合測試（對應 API-01 / OPS-15）。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.config.enabled=false"
        }
)
class GatewayAiFacadeRoutingIntegrationTest {

    private static HttpServer javaFacadeStub;

    @Autowired
    private WebTestClient webTestClient;

    @BeforeAll
    static void startDownstreamJavaFacadeStub() throws IOException {
        javaFacadeStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        javaFacadeStub.createContext("/", GatewayAiFacadeRoutingIntegrationTest::handleFacadeRequest);
        javaFacadeStub.start();
    }

    @AfterAll
    static void stopDownstreamJavaFacadeStub() {
        if (javaFacadeStub != null) {
            javaFacadeStub.stop(0);
        }
    }

    @DynamicPropertySource
    static void registerDiscoveryProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.external-api-service[0].uri",
                () -> "http://127.0.0.1:" + javaFacadeStub.getAddress().getPort()
        );
    }

    @Test
    @DisplayName("Gateway 移除裸 Python 側車與阻擋內部路由，並將合法 Bearer 請求經 StripPrefix 轉發至 Java AI 門面")
    void gatewayBlocksDirectSidecarAndInnerRoutesWhileForwardingAuthenticatedAiFacadeCalls() {
        // 1. 舊有裸 Python 直通與健康路由均不再暴露
        for (String removedPath : new String[]{"/api/ai-py/health", "/api/ai-py/chat", "/api/chat", "/api/tts"}) {
            webTestClient.get()
                    .uri(removedPath)
                    .exchange()
                    .expectStatus().isNotFound();
        }

        // 2. 內部維運回報端點遭 InnerEndpointBlockFilter 阻擋
        webTestClient.post()
                .uri("/api/incidents/inner/report")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"sourceEventKey\":\"evt-1\"}")
                .exchange()
                .expectStatus().isNotFound();

        // 3. 未帶 Bearer Token 呼叫受保護 Java AI 門面回 401
        webTestClient.post()
                .uri("/api/ai/tts")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"text\":\"你好\",\"language\":\"zh\"}")
                .exchange()
                .expectStatus().isUnauthorized();

        // 4. 攜帶合法 Bearer Token 經 Gateway 轉發至 Java 門面（StripPrefix=1 -> /ai/tts 與 /ai/chat）
        webTestClient.post()
                .uri("/api/ai/tts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer valid-gateway-token")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"text\":\"你好\",\"language\":\"zh\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"/ai/tts\""));

        webTestClient.post()
                .uri("/api/ai/chat")
                .header(HttpHeaders.AUTHORIZATION, "Bearer valid-gateway-token")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"messages\":[{\"role\":\"user\",\"content\":\"hi\"}]}")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .value(body -> assertThat(body).contains("\"/ai/chat\""));
    }

    private static void handleFacadeRequest(HttpExchange exchange) throws IOException {
        String authHeader = exchange.getRequestHeaders().getFirst("Authorization");
        String path = exchange.getRequestURI().getPath();
        int status;
        String payload;
        if (!"Bearer valid-gateway-token".equals(authHeader)) {
            status = 401;
            payload = "{\"code\":401,\"errorType\":\"AUTH_ERROR\",\"message\":\"Unauthorized\"}";
        } else {
            status = 200;
            payload = "{\"code\":200,\"path\":\"" + path + "\"}";
        }
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
