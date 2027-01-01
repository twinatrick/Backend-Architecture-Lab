package com.example.BackendArchitectureLab.WebSocket;

import com.example.BackendArchitectureLab.Vo.OperationalIncidentVo;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class IncidentWebSocketHandler extends TextWebSocketHandler {

    private final IncidentReactiveSink incidentReactiveSink;
    private final ObjectMapper objectMapper;
    private final Map<String, Disposable> sessionSubscriptions = new ConcurrentHashMap<>();
    private final Map<String, Disposable> keepAliveSubscriptions = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        Disposable sub = incidentReactiveSink.asFlux()
                .onBackpressureDrop(dropped -> log.debug("慢消費者略過維運事件即時更新: {}", dropped.getIncidentCode()))
                .subscribe(event -> sendIncidentEvent(session, event));
        sessionSubscriptions.put(session.getId(), sub);

        Disposable keepAlive = Flux.interval(Duration.ofSeconds(30))
                .subscribe(tick -> sendPing(session));
        keepAliveSubscriptions.put(session.getId(), keepAlive);
    }

    private void sendIncidentEvent(WebSocketSession session, OperationalIncidentVo event) {
        try {
            if (session.isOpen()) {
                synchronized (session) {
                    session.sendMessage(new TextMessage(objectMapper.writeValueAsString(event)));
                }
            }
        } catch (IOException ex) {
            log.warn("推播維運事件 WebSocket 更新失敗（不遞迴告警）: sessionId={}", session.getId());
        }
    }

    private void sendPing(WebSocketSession session) {
        try {
            if (session.isOpen()) {
                synchronized (session) {
                    session.sendMessage(new PingMessage(ByteBuffer.wrap(new byte[]{0})));
                }
            }
        } catch (IOException ex) {
            log.debug("維運事件 WebSocket Ping 失敗: sessionId={}", session.getId());
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Disposable sub = sessionSubscriptions.remove(session.getId());
        if (sub != null && !sub.isDisposed()) {
            sub.dispose();
        }
        Disposable keepAlive = keepAliveSubscriptions.remove(session.getId());
        if (keepAlive != null && !keepAlive.isDisposed()) {
            keepAlive.dispose();
        }
    }
}
