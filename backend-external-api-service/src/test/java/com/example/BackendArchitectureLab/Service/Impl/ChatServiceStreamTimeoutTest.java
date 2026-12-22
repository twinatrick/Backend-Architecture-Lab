package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Service.IUsageTrackService;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ChatServiceStreamTimeoutTest {

    private static final List<Map<String, String>> SAMPLE_MESSAGES =
            List.of(Map.of("role", "user", "content", "請長篇說明架構"));

    private ChatService buildChatService(
            ExchangeFunction exchangeFunction,
            Duration firstChunkTimeout,
            Duration idleChunkTimeout) {
        WebClient webClient = WebClient.builder().exchangeFunction(exchangeFunction).build();
        ChatService service = new ChatService(
                mock(AiPyServiceFeignClient.class),
                mock(IUsageTrackService.class),
                webClient);
        ReflectionTestUtils.setField(service, "firstChunkTimeout", firstChunkTimeout);
        ReflectionTestUtils.setField(service, "idleChunkTimeout", idleChunkTimeout);
        return service;
    }

    @Test
    void healthyLongStreamExceedingShortRequestTimeoutCompletesWhenChunksKeepFlowing() {
        DefaultDataBufferFactory bufferFactory = new DefaultDataBufferFactory();

        StepVerifier.withVirtualTime(() -> {
            ExchangeFunction exchangeFunction = request -> {
                Flux<DataBuffer> bodyFlux = Flux.interval(Duration.ofSeconds(15))
                        .take(5)
                        .map(idx -> bufferFactory.wrap(("data: token-" + idx + "\n\n").getBytes(StandardCharsets.UTF_8)));
                return Mono.just(ClientResponse.create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                        .body(bodyFlux)
                        .build());
            };
            ChatService service = buildChatService(exchangeFunction, Duration.ofSeconds(30), Duration.ofSeconds(45));
            return service.streamChat(SAMPLE_MESSAGES, 0.7);
        })
                // 總時長 75 秒（遠超一般短請求 10s 與首回應 30s），但每 15s 持續輸出（< 45s 閒置逾時），不得被誤殺
                .thenAwait(Duration.ofSeconds(75))
                .expectNext("token-0", "token-1", "token-2", "token-3", "token-4")
                .expectComplete()
                .verify(Duration.ofSeconds(5));
    }

    @Test
    void stalledBeforeFirstTokenFailsAtFirstChunkTimeoutAndCancelsUpstream() {
        AtomicBoolean upstreamCancelled = new AtomicBoolean(false);

        StepVerifier.withVirtualTime(() -> {
            ExchangeFunction exchangeFunction = request -> {
                Flux<DataBuffer> stalledBody = Flux.<DataBuffer>never()
                        .doOnCancel(() -> upstreamCancelled.set(true));
                return Mono.just(ClientResponse.create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                        .body(stalledBody)
                        .build());
            };
            ChatService service = buildChatService(exchangeFunction, Duration.ofSeconds(12), Duration.ofSeconds(45));
            return service.streamChat(SAMPLE_MESSAGES, 0.7);
        })
                .thenAwait(Duration.ofSeconds(12))
                .expectError(TimeoutException.class)
                .verify(Duration.ofSeconds(5));

        assertThat(upstreamCancelled.get()).isTrue();
    }

    @Test
    void stalledAfterFirstTokenFailsAtIdleChunkTimeoutAndClientCancelReleasesUpstream() {
        DefaultDataBufferFactory bufferFactory = new DefaultDataBufferFactory();
        AtomicBoolean idleUpstreamCancelled = new AtomicBoolean(false);

        StepVerifier.withVirtualTime(() -> {
            ExchangeFunction exchangeFunction = request -> {
                Flux<DataBuffer> stallMidway = Flux.concat(
                                Mono.just(bufferFactory.wrap("data: first\n\n".getBytes(StandardCharsets.UTF_8))),
                                Flux.<DataBuffer>never())
                        .doOnCancel(() -> idleUpstreamCancelled.set(true));
                return Mono.just(ClientResponse.create(HttpStatus.OK)
                        .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                        .body(stallMidway)
                        .build());
            };
            ChatService service = buildChatService(exchangeFunction, Duration.ofSeconds(10), Duration.ofSeconds(20));
            return service.streamChat(SAMPLE_MESSAGES, 0.7);
        })
                .expectNext("first")
                .thenAwait(Duration.ofSeconds(20))
                .expectError(TimeoutException.class)
                .verify(Duration.ofSeconds(5));

        assertThat(idleUpstreamCancelled.get()).isTrue();

        // 客戶端主動中斷連線時，上游串流訂閱亦須立即釋放
        AtomicBoolean clientDisconnectReleased = new AtomicBoolean(false);
        ExchangeFunction disconnectExchange = request -> Mono.just(ClientResponse.create(HttpStatus.OK)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.TEXT_EVENT_STREAM_VALUE)
                .body(Flux.<DataBuffer>never().doOnCancel(() -> clientDisconnectReleased.set(true)))
                .build());
        ChatService service = buildChatService(disconnectExchange, Duration.ofSeconds(30), Duration.ofSeconds(45));
        Disposable subscription = service.streamChat(SAMPLE_MESSAGES, 0.7).subscribe();
        subscription.dispose();
        assertThat(clientDisconnectReleased.get()).isTrue();
    }
}
