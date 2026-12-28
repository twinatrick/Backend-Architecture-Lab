package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Service.IApiFetcher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
public class CallApi implements IApiFetcher {

    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final Set<String> allowedHosts;

    public CallApi(
            @Value("${aquark.http.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${aquark.http.read-timeout-ms:15000}") int readTimeoutMs,
            @Value("${aquark.http.allowed-hosts:app.aquark.com.tw}") String allowedHostsCsv) {
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0) {
            throw new IllegalArgumentException("HTTP 連線與讀取逾時必須大於 0 毫秒");
        }
        Set<String> parsedHosts = parseAllowedHosts(allowedHostsCsv);
        if (parsedHosts.isEmpty()) {
            throw new IllegalArgumentException("外部水情 API 允許主機白名單不得為空");
        }
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
        this.allowedHosts = parsedHosts;
    }

    @Override
    public String get(String urlStr) throws IOException {
        URI targetUri = validateAndParseUri(urlStr);
        log.debug("CallApi.get [url={}]", targetUri);
        HttpURLConnection con = (HttpURLConnection) targetUri.toURL().openConnection();
        try {
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(connectTimeoutMs);
            con.setReadTimeout(readTimeoutMs);
            con.setRequestMethod("GET");
            con.setRequestProperty("Accept", "application/json");
            return readResponse(con);
        } finally {
            con.disconnect();
        }
    }

    private URI validateAndParseUri(String urlStr) {
        if (urlStr == null || urlStr.isBlank()) {
            throw new IllegalArgumentException("外部水情 API URL 不得為空");
        }
        URI uri = URI.create(urlStr.trim());
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("外部水情 API 僅允許 http 或 https 協定");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isEmpty() || !allowedHosts.contains(host)) {
            throw new IllegalArgumentException("外部水情 API 目標主機未列入允許清單: " + host);
        }
        return uri;
    }

    private static Set<String> parseAllowedHosts(String allowedHostsCsv) {
        if (allowedHostsCsv == null || allowedHostsCsv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(allowedHostsCsv.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .map(item -> item.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String readResponse(HttpURLConnection conn) throws IOException {
        int status = conn.getResponseCode();
        if (status >= 200 && status < 300) {
            return readStream(conn.getInputStream());
        }
        String errorDetail = readStream(conn.getErrorStream());
        log.warn("外部水情 API 回應非成功狀態 [status={}, bodyLength={}]", status, errorDetail.length());
        throw new IOException("外部水情 API 請求失敗，HTTP 狀態碼: " + status);
    }

    private static String readStream(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                response.append(line.trim());
            }
            return response.toString();
        }
    }
}
