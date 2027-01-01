package com.example.BackendArchitectureLab.Config;

import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;

@Configuration
public class WebClientConfig {

    @Bean
    public WebClient aiPyWebClient(
            @Value("${ai.py.service.url:http://ai-py-service}") String aiPyServiceUrl,
            @Value("${ai.stream.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${ai.stream.max-connection-duration:15m}") Duration maxConnectionDuration) {
        HttpClient streamingHttpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(maxConnectionDuration);
        return WebClient.builder()
                .baseUrl(aiPyServiceUrl)
                .clientConnector(new ReactorClientHttpConnector(streamingHttpClient))
                .build();
    }

    @Bean
    public WebClient.Builder webClientBuilder(
            @Value("${http.webclient.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${http.webclient.response-timeout:60s}") Duration responseTimeout) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMs)
                .responseTimeout(responseTimeout);
        return WebClient.builder()
                .clientConnector(new ReactorClientHttpConnector(httpClient));
    }
}
