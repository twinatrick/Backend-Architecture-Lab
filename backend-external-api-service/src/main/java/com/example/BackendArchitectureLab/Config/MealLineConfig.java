package com.example.BackendArchitectureLab.Config;

import com.linecorp.bot.client.LineMessagingClient;
import com.linecorp.bot.client.exception.ConflictException;
import com.linecorp.bot.model.PushMessage;
import com.linecorp.bot.model.ReplyMessage;
import com.linecorp.bot.model.message.TextMessage;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Interceptor;
import okhttp3.Request;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletionException;

@Slf4j
@Configuration
public class MealLineConfig {
    static final String LINE_RETRY_KEY_HEADER = "X-Line-Retry-Key";

    @Bean
    public MealLineClient mealLineClient(MealProperties properties) {
        return new SdkMealLineClient(properties);
    }

    static final class SdkMealLineClient implements MealLineClient {
        private static final long CONNECT_TIMEOUT_MS = 5_000L;
        private static final long IO_TIMEOUT_MS = 10_000L;

        private final MealProperties properties;
        private final ThreadLocal<UUID> retryKeyHolder = new ThreadLocal<>();
        private volatile LineMessagingClient client;

        SdkMealLineClient(MealProperties properties) {
            this.properties = properties;
        }

        @Override
        public boolean isConfigured() {
            return properties.getLineChannelToken() != null && !properties.getLineChannelToken().isBlank()
                    && properties.getLineChannelSecret() != null && !properties.getLineChannelSecret().isBlank();
        }

        private LineMessagingClient client() {
            if (!isConfigured()) {
                throw new IllegalStateException("飲食專用 LINE Bot 尚未啟用或未設定憑證");
            }
            LineMessagingClient current = client;
            if (current == null) {
                synchronized (this) {
                    current = client;
                    if (current == null) {
                        current = buildMessagingClient(properties.getLineChannelToken());
                        client = current;
                    }
                }
            }
            return current;
        }

        private LineMessagingClient buildMessagingClient(String channelToken) {
            Interceptor retryKeyInterceptor = chain -> {
                Request original = chain.request();
                UUID retryKey = retryKeyHolder.get();
                if (retryKey == null) {
                    return chain.proceed(original);
                }
                Request enriched = original.newBuilder()
                        .header(LINE_RETRY_KEY_HEADER, retryKey.toString().toLowerCase(Locale.ROOT))
                        .build();
                return chain.proceed(enriched);
            };
            return LineMessagingClient.builder(channelToken)
                    .connectTimeout(CONNECT_TIMEOUT_MS)
                    .readTimeout(IO_TIMEOUT_MS)
                    .writeTimeout(IO_TIMEOUT_MS)
                    .additionalInterceptors(List.of(retryKeyInterceptor))
                    .build();
        }

        @Override
        public void replyText(String replyToken, String text) {
            if (replyToken == null || replyToken.isBlank()) {
                return;
            }
            client().replyMessage(new ReplyMessage(replyToken, new TextMessage(text))).join();
        }

        @Override
        public void pushText(String lineUserId, String text) {
            pushText(lineUserId, text, null);
        }

        @Override
        public void pushText(String lineUserId, String text, UUID retryKey) {
            if (retryKey != null) {
                retryKeyHolder.set(retryKey);
            }
            try {
                client().pushMessage(new PushMessage(lineUserId, new TextMessage(text))).join();
            } catch (CompletionException ex) {
                if (retryKey != null && hasConflictCause(ex)) {
                    log.info("LINE 推播命中 X-Line-Retry-Key 冪等去重（409），視為先前請求已送達: retryKey={}", retryKey);
                    return;
                }
                throw ex;
            } finally {
                retryKeyHolder.remove();
            }
        }

        static boolean hasConflictCause(Throwable throwable) {
            Throwable cursor = throwable;
            int depth = 0;
            while (cursor != null && depth < 8) {
                if (cursor instanceof ConflictException) {
                    return true;
                }
                cursor = cursor.getCause();
                depth++;
            }
            return false;
        }
    }
}
