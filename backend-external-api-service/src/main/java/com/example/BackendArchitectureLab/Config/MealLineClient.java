package com.example.BackendArchitectureLab.Config;

import java.util.UUID;

public interface MealLineClient {
    boolean isConfigured();

    void replyText(String replyToken, String text);

    void pushText(String lineUserId, String text);

    default void pushText(String lineUserId, String text, UUID retryKey) {
        pushText(lineUserId, text);
    }
}
