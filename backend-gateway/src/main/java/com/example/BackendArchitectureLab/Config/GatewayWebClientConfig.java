package com.example.BackendArchitectureLab.Config;

import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

/**
 * Gateway 內部管理查詢（如 OpenAPI 規格聚合）使用的有界逾時 WebClient。
 */
@Configuration
public class GatewayWebClientConfig {

    @Bean
    public WebClient gatewayInternalWebClient(
            @Value("${gateway.openapi.connect-timeout-ms:3000}") int connectTimeoutMs,
            @Value("${gateway.openapi.response-timeout-ms:8000}") long responseTimeoutMs) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(Duration.ofMillis(responseTimeoutMs));
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }
}
