package com.example.BackendArchitectureLab.Util;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 維運收件匣與死信診斷資料遮蔽及長度裁剪工具。
 */
public final class OperationalDiagnosticSanitizer {

    public static final int DEFAULT_SUMMARY_MAX_CHARS = 300;
    public static final int DEFAULT_SAMPLE_MAX_CHARS = 1500;
    public static final int DEFAULT_HEADERS_MAX_CHARS = 1024;
    public static final int DEFAULT_RAW_PAYLOAD_MAX_BYTES = 4096;

    private static final Pattern BEARER_PATTERN = Pattern.compile(
            "(?i)(bearer\\s+)[A-Za-z0-9._~+/-]+=*");
    private static final Pattern KV_SECRET_PATTERN = Pattern.compile(
            "(?i)(\"?(?:password|passwd|pwd|secret|token|api[_-]?key|access[_-]?token|refresh[_-]?token|authorization|x-incident-reporter-token|cookie)\"?\\s*[:=]\\s*\"?)([^\"\\s,;}{\\]\\[]+)(\"?)");
    private static final Pattern DISCORD_WEBHOOK_PATTERN = Pattern.compile(
            "(?i)(https?://(?:ptb\\.|canary\\.)?discord(?:app)?\\.com/api/webhooks/\\d+/)([A-Za-z0-9_-]+)");
    private static final Pattern PROVIDER_KEY_PATTERN = Pattern.compile(
            "\\b(sk-[A-Za-z0-9_-]{12,}|AIza[0-9A-Za-z_-]{16,}|gsk_[A-Za-z0-9_-]{12,}|ghp_[A-Za-z0-9]{16,})\\b");
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern CODE_CLEAN_PATTERN = Pattern.compile("[^A-Z0-9_:-]");
    private static final Pattern SCOPE_CLEAN_PATTERN = Pattern.compile("[^A-Za-z0-9._:/-]");

    private OperationalDiagnosticSanitizer() {
    }

    public static String sanitize(String input, int maxChars) {
        return redactAndTruncate(input, maxChars);
    }

    public static String redactAndTruncate(String input, int maxChars) {
        if (input == null || input.isBlank() || maxChars <= 0) {
            return "";
        }
        String sanitized = BEARER_PATTERN.matcher(input).replaceAll("$1[REDACTED]");
        sanitized = DISCORD_WEBHOOK_PATTERN.matcher(sanitized).replaceAll("$1[REDACTED]");
        sanitized = KV_SECRET_PATTERN.matcher(sanitized).replaceAll("$1[REDACTED]$3");
        sanitized = PROVIDER_KEY_PATTERN.matcher(sanitized).replaceAll("[REDACTED_KEY]");
        sanitized = sanitized.replace('\u0000', ' ').trim();
        if (sanitized.length() <= maxChars) {
            return sanitized;
        }
        int cut = Math.max(0, maxChars - 14);
        return sanitized.substring(0, cut) + "...[TRUNCATED]";
    }

    public static String normalizeErrorCode(String rawErrorCode) {
        if (rawErrorCode == null || rawErrorCode.isBlank()) {
            return "UNKNOWN";
        }
        String withoutUuid = UUID_PATTERN.matcher(rawErrorCode.trim()).replaceAll("");
        String upper = withoutUuid.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        String cleaned = CODE_CLEAN_PATTERN.matcher(upper).replaceAll("");
        cleaned = cleaned.replaceAll("_+", "_").replaceAll("^[:_-]+|[:_-]+$", "");
        if (cleaned.isBlank()) {
            return "UNKNOWN";
        }
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    public static String normalizeIncidentType(String rawIncidentType) {
        if (rawIncidentType == null || rawIncidentType.isBlank()) {
            return "UNKNOWN";
        }
        String withoutUuid = UUID_PATTERN.matcher(rawIncidentType.trim()).replaceAll("");
        String upper = withoutUuid.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        String cleaned = CODE_CLEAN_PATTERN.matcher(upper).replaceAll("");
        if (cleaned.isBlank()) {
            return "UNKNOWN";
        }
        return cleaned.length() > 64 ? cleaned.substring(0, 64) : cleaned;
    }

    public static String normalizeFaultScope(String rawFaultScope) {
        if (rawFaultScope == null || rawFaultScope.isBlank()) {
            return "unknown";
        }
        String withoutUuid = UUID_PATTERN.matcher(rawFaultScope.trim()).replaceAll("id");
        String cleaned = SCOPE_CLEAN_PATTERN.matcher(withoutUuid).replaceAll("_");
        if (cleaned.isBlank()) {
            return "unknown";
        }
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }

    public static BoundedBytes boundBytes(byte[] rawBytes, int maxBytes) {
        if (rawBytes == null || rawBytes.length == 0) {
            return new BoundedBytes(new byte[0], 0, false);
        }
        int cap = Math.max(1, maxBytes);
        if (rawBytes.length <= cap) {
            return new BoundedBytes(Arrays.copyOf(rawBytes, rawBytes.length), rawBytes.length, false);
        }
        return new BoundedBytes(Arrays.copyOf(rawBytes, cap), rawBytes.length, true);
    }

    public static String previewBytesSafely(byte[] rawBytes, int maxChars) {
        if (rawBytes == null || rawBytes.length == 0) {
            return "";
        }
        int sampleBytes = Math.min(rawBytes.length, Math.max(64, maxChars * 2));
        String decoded = new String(rawBytes, 0, sampleBytes, StandardCharsets.UTF_8);
        return redactAndTruncate(decoded, maxChars);
    }

    public record BoundedBytes(byte[] data, int originalSize, boolean truncated) {
    }
}
