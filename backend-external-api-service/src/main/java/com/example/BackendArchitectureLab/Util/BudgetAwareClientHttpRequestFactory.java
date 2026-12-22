package com.example.BackendArchitectureLab.Util;

import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.OptionalLong;

/**
 * 具備明確預設 connect/read timeout，並自動依 {@link AiAttemptDeadlineContext} 剩餘總預算動態收緊單次請求逾時。
 */
public class BudgetAwareClientHttpRequestFactory implements ClientHttpRequestFactory {

    private final int defaultConnectTimeoutMs;
    private final int defaultReadTimeoutMs;

    public BudgetAwareClientHttpRequestFactory(int defaultConnectTimeoutMs, int defaultReadTimeoutMs) {
        if (defaultConnectTimeoutMs <= 0 || defaultReadTimeoutMs <= 0) {
            throw new IllegalArgumentException("HTTP connect/read timeout 必須為正整數毫秒");
        }
        this.defaultConnectTimeoutMs = defaultConnectTimeoutMs;
        this.defaultReadTimeoutMs = defaultReadTimeoutMs;
    }

    @Override
    public ClientHttpRequest createRequest(URI uri, HttpMethod httpMethod) throws IOException {
        EffectiveTimeouts effective = resolveEffectiveTimeouts();
        SimpleClientHttpRequestFactory delegate = new SimpleClientHttpRequestFactory();
        delegate.setConnectTimeout(effective.connectTimeoutMs());
        delegate.setReadTimeout(effective.readTimeoutMs());
        return delegate.createRequest(uri, httpMethod);
    }

    EffectiveTimeouts resolveEffectiveTimeouts() throws SocketTimeoutException {
        OptionalLong remaining = AiAttemptDeadlineContext.remainingMillis();
        if (remaining.isEmpty()) {
            return new EffectiveTimeouts(defaultConnectTimeoutMs, defaultReadTimeoutMs);
        }
        long remainingMs = remaining.getAsLong();
        if (remainingMs <= 0) {
            throw new SocketTimeoutException("AI 模型池總時間預算已耗盡");
        }
        int clampedRemaining = remainingMs > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) remainingMs;
        int connectMs = Math.max(1, Math.min(defaultConnectTimeoutMs, clampedRemaining));
        int readMs = Math.max(1, Math.min(defaultReadTimeoutMs, clampedRemaining));
        return new EffectiveTimeouts(connectMs, readMs);
    }

    record EffectiveTimeouts(int connectTimeoutMs, int readTimeoutMs) {
    }
}
