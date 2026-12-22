package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Request.ChatRequest;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import com.example.BackendArchitectureLab.Service.IChatService;
import com.example.BackendArchitectureLab.Service.IUsageTrackService;
import com.example.BackendArchitectureLab.Vo.ChatResponseVo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService implements IChatService {

    private final AiPyServiceFeignClient aiPyServiceFeignClient;
    private final IUsageTrackService usageTrackService;
    private final WebClient aiPyWebClient;

    @Value("${ai.stream.first-chunk-timeout:30s}")
    private Duration firstChunkTimeout = Duration.ofSeconds(30);

    @Value("${ai.stream.idle-chunk-timeout:45s}")
    private Duration idleChunkTimeout = Duration.ofSeconds(45);

    @Override
    public ChatResponseVo chat(List<Map<String, String>> messages, Double temperature) {
        ChatRequest request = ChatRequest.builder()
                .messages(messages)
                .temperature(temperature)
                .stream(false)
                .build();
        ChatResponseVo response = aiPyServiceFeignClient.chat(request);
        usageTrackService.track("chat", "chat", "message", (long) messages.size());
        return response;
    }

    @Override
    public Flux<String> streamChat(List<Map<String, String>> messages, Double temperature) {
        if (messages == null || messages.isEmpty()) {
            return Flux.empty();
        }

        ChatRequest request = ChatRequest.builder()
                .messages(messages)
                .temperature(temperature)
                .stream(true)
                .build();

        Duration effectiveFirstTimeout = firstChunkTimeout != null ? firstChunkTimeout : Duration.ofSeconds(30);
        Duration effectiveIdleTimeout = idleChunkTimeout != null ? idleChunkTimeout : Duration.ofSeconds(45);

        return aiPyWebClient.post()
                .uri("/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .retrieve()
                .bodyToFlux(String.class)
                .filter(chunk -> chunk != null && !chunk.isBlank())
                .timeout(
                        Mono.delay(effectiveFirstTimeout),
                        chunk -> Mono.delay(effectiveIdleTimeout))
                .doOnComplete(() -> usageTrackService.track("chat", "chat-stream", "message", (long) messages.size()))
                .doOnError(err -> log.error("AI 串流調用異常", err));
    }
}
