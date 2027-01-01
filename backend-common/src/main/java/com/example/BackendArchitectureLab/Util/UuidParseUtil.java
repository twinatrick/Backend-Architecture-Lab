package com.example.BackendArchitectureLab.Util;

import java.util.UUID;

/**
 * 統一字串轉 {@link UUID} 解析輔助工具，消除各服務重複的 {@code mapUuid} 私有方法並明確區分嚴格與寬容語意。
 */
public final class UuidParseUtil {

    private UuidParseUtil() {
    }

    /**
     * 當輸入為 {@code null} 或空白時回傳 {@code null}；否則依 {@link UUID#fromString(String)} 嚴格解析，格式非法時拋出
     * {@link IllegalArgumentException}。
     */
    public static UUID parseNonBlank(String raw) {
        return raw == null || raw.isBlank() ? null : UUID.fromString(raw);
    }

    /**
     * 當輸入為 {@code null}、空白或非合法 UUID 格式時均回傳 {@code null}（不拋出例外）。
     */
    public static UUID tryParseNonBlank(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
