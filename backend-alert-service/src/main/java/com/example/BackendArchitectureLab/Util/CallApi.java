package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Service.IApiFetcher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class CallApi implements IApiFetcher {

    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public CallApi(
            @Value("${aquark.http.connect-timeout-ms:5000}") int connectTimeoutMs,
            @Value("${aquark.http.read-timeout-ms:15000}") int readTimeoutMs) {
        if (connectTimeoutMs <= 0 || readTimeoutMs <= 0) {
            throw new IllegalArgumentException("HTTP 連線與讀取逾時必須大於 0 毫秒");
        }
        this.connectTimeoutMs = connectTimeoutMs;
        this.readTimeoutMs = readTimeoutMs;
    }

    @Override
    public String get(String urlStr) throws IOException {
        log.debug("CallApi.get [url={}]", urlStr);
        HttpURLConnection con = (HttpURLConnection) URI.create(urlStr).toURL().openConnection();
        try {
            con.setConnectTimeout(connectTimeoutMs);
            con.setReadTimeout(readTimeoutMs);
            con.setRequestMethod("GET");
            con.setRequestProperty("Accept", "application/json");
            return readResponse(con);
        } finally {
            con.disconnect();
        }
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
