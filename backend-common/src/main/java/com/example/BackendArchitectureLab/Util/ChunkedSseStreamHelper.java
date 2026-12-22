package com.example.BackendArchitectureLab.Util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;
import java.util.function.BiFunction;

/**
 * 統一雙軌檢索之分塊 SSE 串流輔助元件（含心跳保活、完成與錯誤事件）。
 */
@Slf4j
public final class ChunkedSseStreamHelper {

    private static final int MIN_CHUNK_SIZE = 10;
    private static final int MAX_CHUNK_SIZE = 1000;
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    private ChunkedSseStreamHelper() {
    }

    public static <T> Flux<ServerSentEvent<List<T>>> stream(
            String resourceLabel,
            int requestedChunkSize,
            BiFunction<Integer, Integer, Page<T>> pageFetcher) {
        return streamPaged(requestedChunkSize, resourceLabel, pageFetcher);
    }

    public static <T> Flux<ServerSentEvent<List<T>>> streamPaged(
            int requestedChunkSize,
            String resourceLabel,
            BiFunction<Integer, Integer, Page<T>> pageFetcher) {
        final int safeChunkSize = Math.max(MIN_CHUNK_SIZE, Math.min(requestedChunkSize, MAX_CHUNK_SIZE));

        Flux<ServerSentEvent<List<T>>> dataFlux = Flux.<ServerSentEvent<List<T>>, Integer>generate(
                () -> 0,
                (page, sink) -> {
                    try {
                        Page<T> currentPage = pageFetcher.apply(page, safeChunkSize);
                        List<T> content = currentPage.getContent();
                        if (content.isEmpty()) {
                            sink.complete();
                            return page;
                        }
                        sink.next(ServerSentEvent.<List<T>>builder()
                                .event("chunk")
                                .id(String.valueOf(page))
                                .data(content)
                                .build());
                        if (currentPage.isLast()) {
                            sink.complete();
                        }
                        return page + 1;
                    } catch (Exception ex) {
                        log.error("Error streaming {} at page {}: {}", resourceLabel, page, ex.getMessage(), ex);
                        sink.error(ex);
                        return page;
                    }
                }
        ).subscribeOn(Schedulers.boundedElastic());

        ServerSentEvent<List<T>> completeEvent = ServerSentEvent.<List<T>>builder()
                .event("complete")
                .data(List.of())
                .build();

        Flux<ServerSentEvent<List<T>>> heartbeatFlux = Flux.interval(HEARTBEAT_INTERVAL)
                .map(sequence -> ServerSentEvent.<List<T>>builder()
                        .comment("keep-alive")
                        .build());

        return Flux.merge(Flux.concat(dataFlux, Flux.just(completeEvent)), heartbeatFlux)
                .takeUntil(event -> "complete".equals(event.event()))
                .doOnCancel(() -> log.info("Client cancelled {} stream", resourceLabel))
                .onErrorResume(ex -> {
                    log.error("Fatal error during {} streaming: {}", resourceLabel, ex.getMessage(), ex);
                    return Flux.just(ServerSentEvent.<List<T>>builder()
                            .event("error")
                            .data(List.of())
                            .build());
                });
    }
}
