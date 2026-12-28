package com.example.BackendArchitectureLab.Util;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CallApiTest {

    private HttpServer server;
    private int port;
    private CallApi callApi;

    @BeforeEach
    void setUp() throws IOException {
        callApi = new CallApi(2000, 2000, "127.0.0.1");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void get_whenSuccessResponse_shouldReturnResponseBody() throws IOException {
        server.createContext("/api/success", exchange -> {
            byte[] response = "{\"status\":\"ok\"}".getBytes();
            exchange.sendResponseHeaders(200, response.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response);
            }
        });

        String result = callApi.get("http://127.0.0.1:" + port + "/api/success");
        assertEquals("{\"status\":\"ok\"}", result);
    }

    @Test
    void get_whenErrorResponseWithOrWithoutBody_shouldThrowIOExceptionSafely() {
        server.createContext("/api/error", exchange -> {
            byte[] response = "{\"error\":\"not found\"}".getBytes();
            exchange.sendResponseHeaders(404, response.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(response);
            }
        });
        server.createContext("/api/empty-error", exchange -> {
            exchange.sendResponseHeaders(502, -1);
            exchange.close();
        });

        IOException ex404 = assertThrows(IOException.class,
                () -> callApi.get("http://127.0.0.1:" + port + "/api/error"));
        assertTrue(ex404.getMessage().contains("404"));

        IOException ex502 = assertThrows(IOException.class,
                () -> callApi.get("http://127.0.0.1:" + port + "/api/empty-error"));
        assertTrue(ex502.getMessage().contains("502"));
    }

    @Test
    void get_whenServerExceedsReadTimeout_shouldFailWithSocketTimeout() {
        CallApi shortReadTimeoutApi = new CallApi(1000, 120, "127.0.0.1");
        CountDownLatch releaseLatch = new CountDownLatch(1);
        server.createContext("/api/slow", exchange -> {
            try {
                releaseLatch.await(2, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });

        try {
            assertThrows(SocketTimeoutException.class,
                    () -> shortReadTimeoutApi.get("http://127.0.0.1:" + port + "/api/slow"));
        } finally {
            releaseLatch.countDown();
        }
    }

    @Test
    void constructor_whenNonPositiveTimeoutOrBlankAllowlist_shouldReject() {
        assertThrows(IllegalArgumentException.class, () -> new CallApi(0, 1000, "app.aquark.com.tw"));
        assertThrows(IllegalArgumentException.class, () -> new CallApi(1000, -1, "app.aquark.com.tw"));
        assertThrows(IllegalArgumentException.class, () -> new CallApi(1000, 1000, "   "));
    }

    @Test
    void get_whenDisallowedSchemeOrHost_shouldRejectBeforeOpeningConnection() {
        assertThrows(IllegalArgumentException.class,
                () -> callApi.get("file:///etc/passwd"));
        assertThrows(IllegalArgumentException.class,
                () -> callApi.get("https://evil.example.com/api/raw"));
    }
}
