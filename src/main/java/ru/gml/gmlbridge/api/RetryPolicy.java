package ru.gml.gmlbridge.api;

import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure retry/backoff policy, unit-testable without any network. */
public final class RetryPolicy {
    public record Decision(boolean retry, long delayMs, String reason) {
        public static Decision no(String reason) {
            return new Decision(false, 0, reason);
        }
    }

    private RetryPolicy() {
    }

    public static Decision decide(int attempt, int maxRetries, int status, Map<String, List<String>> headers,
                                  long baseBackoffMs, int maxRetryAfterSeconds, Throwable error) {
        if (attempt >= maxRetries) {
            return Decision.no("retry limit reached");
        }
        if (error != null) {
            return new Decision(true, backoff(attempt, baseBackoffMs), "network error");
        }
        if (!isRetryable(status)) {
            return Decision.no("non-retryable status " + status);
        }
        long retryAfter = parseRetryAfterMs(header(headers, "Retry-After"));
        if (retryAfter >= 0) {
            long cap = maxRetryAfterSeconds <= 0 ? Long.MAX_VALUE : maxRetryAfterSeconds * 1000L;
            return new Decision(true, Math.min(retryAfter, cap), "Retry-After");
        }
        return new Decision(true, backoff(attempt, baseBackoffMs), "status " + status);
    }

    public static boolean isRetryable(int status) {
        return status == 408 || status == 425 || status == 429 || status == 500 || status == 502
                || status == 503 || status == 504;
    }

    public static long backoff(int attempt, long baseBackoffMs) {
        long base = Math.max(50, baseBackoffMs);
        int exponent = Math.min(Math.max(0, attempt), 6);
        long delay = base * (1L << exponent);
        return Math.min(delay, 30_000L);
    }

    /** Supports both delta-seconds and HTTP-date forms. Returns -1 when absent or invalid. */
    public static long parseRetryAfterMs(String value) {
        if (value == null || value.isBlank()) {
            return -1;
        }
        String trimmed = value.trim();
        try {
            long seconds = Long.parseLong(trimmed);
            return Math.max(0, seconds * 1000L);
        } catch (NumberFormatException ignored) {
        }
        try {
            Instant instant = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            return Math.max(0, Duration.between(Instant.now(), instant).toMillis());
        } catch (DateTimeParseException ignored) {
            return -1;
        }
    }

    private static String header(Map<String, List<String>> headers, String name) {
        if (headers == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name) && !entry.getValue().isEmpty()) {
                return entry.getValue().get(0);
            }
        }
        return null;
    }

    public static String summarize(int status) {
        return switch (status) {
            case 400 -> "bad_request";
            case 401 -> "unauthorized";
            case 403 -> "forbidden";
            case 404 -> "not_found";
            case 409 -> "conflict";
            case 429 -> "rate_limited";
            default -> status >= 500 ? "server_error" : "http_error_" + status;
        };
    }
}
