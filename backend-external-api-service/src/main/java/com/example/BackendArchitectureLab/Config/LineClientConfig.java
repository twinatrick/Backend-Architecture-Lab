package com.example.BackendArchitectureLab.Config;

import com.linecorp.bot.client.LineBlobClient;
import com.linecorp.bot.client.LineMessagingClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class LineClientConfig {
    private static final long CONNECT_TIMEOUT_MS = 5_000L;
    private static final long MESSAGING_IO_TIMEOUT_MS = 15_000L;
    private static final long BLOB_IO_TIMEOUT_MS = 30_000L;

    @Bean
    @Primary
    @Qualifier("gfLineMessagingClient")
    public LineMessagingClient gfLineMessagingClient(
            @Value("${line.gf.channel-token:}") String token) {
        if (token.isBlank()) {
            return null;
        }
        return LineMessagingClient.builder(token)
                .connectTimeout(CONNECT_TIMEOUT_MS)
                .readTimeout(MESSAGING_IO_TIMEOUT_MS)
                .writeTimeout(MESSAGING_IO_TIMEOUT_MS)
                .build();
    }

    @Bean
    @Qualifier("gfLineBlobClient")
    public LineBlobClient gfLineBlobClient(
            @Value("${line.gf.channel-token:}") String token) {
        if (token.isBlank()) {
            return null;
        }
        return LineBlobClient.builder(token)
                .connectTimeout(CONNECT_TIMEOUT_MS)
                .readTimeout(BLOB_IO_TIMEOUT_MS)
                .writeTimeout(BLOB_IO_TIMEOUT_MS)
                .build();
    }

    @Bean
    @Qualifier("diaryLineMessagingClient")
    public LineMessagingClient diaryLineMessagingClient(
            @Value("${line.diary.channel-token:}") String token) {
        if (token.isBlank()) {
            return null;
        }
        return LineMessagingClient.builder(token)
                .connectTimeout(CONNECT_TIMEOUT_MS)
                .readTimeout(MESSAGING_IO_TIMEOUT_MS)
                .writeTimeout(MESSAGING_IO_TIMEOUT_MS)
                .build();
    }

    @Bean
    @Qualifier("diaryLineBlobClient")
    public LineBlobClient diaryLineBlobClient(
            @Value("${line.diary.channel-token:}") String token) {
        if (token.isBlank()) {
            return null;
        }
        return LineBlobClient.builder(token)
                .connectTimeout(CONNECT_TIMEOUT_MS)
                .readTimeout(BLOB_IO_TIMEOUT_MS)
                .writeTimeout(BLOB_IO_TIMEOUT_MS)
                .build();
    }
}
