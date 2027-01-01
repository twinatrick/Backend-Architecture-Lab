package com.example.BackendArchitectureLab.Config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import java.net.ConnectException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GatewayErrorHandlerTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final GatewayErrorHandler handler = new GatewayErrorHandler(mapper);

    @Test
    void wrappedConnectionFailureReturns502WithoutInternalDetails() throws Exception {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/ai/chat"));
        handler.handle(exchange, new IllegalStateException("內部診斷",
                new ConnectException("private-host:5001"))).block();

        assertEquals(HttpStatus.BAD_GATEWAY, exchange.getResponse().getStatusCode());
        String body = exchange.getResponse().getBodyAsString().block();
        JsonNode response = mapper.readTree(body);
        assertEquals(502, response.get("code").asInt());
        assertEquals("UPSTREAM_UNAVAILABLE", response.get("errorType").asText());
        assertFalse(body.contains("private-host"));
    }

    @Test
    void unrelatedErrorContinuesToNextHandler() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/missing"));
        IllegalArgumentException failure = new IllegalArgumentException("非連線錯誤");
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> handler.handle(exchange, failure).block()));
    }

    @Test
    void committedResponseIsNotOverwritten() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/stream"));
        exchange.getResponse().setStatusCode(HttpStatus.OK);
        exchange.getResponse().setComplete().block();
        IllegalStateException failure = new IllegalStateException(new ConnectException("斷線"));
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> handler.handle(exchange, failure).block()));
        assertEquals(HttpStatus.OK, exchange.getResponse().getStatusCode());
    }
}
