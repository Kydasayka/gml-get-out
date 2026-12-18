package ru.gml.gmlgetout.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import ru.gml.gmlgetout.util.Redactor;

import java.util.List;
import java.util.Map;

/** A transport-independent GML error. The raw response body is never logged. */
public final class GmlApiException extends RuntimeException {
    private final int statusCode;
    private final String errorCode;
    private final Integer retryAfterSeconds;
    private final String traceId;
    private final JsonElement details;

    public GmlApiException(int statusCode, String errorCode, String message, Integer retryAfterSeconds,
                           String traceId, JsonElement details) {
        super(message == null || message.isBlank() ? "GML request failed (" + statusCode + ")" : message);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
        this.retryAfterSeconds = retryAfterSeconds;
        this.traceId = traceId;
        this.details = details;
    }

    public GmlApiException(int statusCode, String errorCode, String message) {
        this(statusCode, errorCode, message, null, null, null);
    }

    public GmlApiException(int statusCode, String errorCode, String message, Integer retryAfterSeconds) {
        this(statusCode, errorCode, message, retryAfterSeconds, null, null);
    }

    public int statusCode() {
        return statusCode;
    }

    public String errorCode() {
        return errorCode;
    }

    public Integer retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public String traceId() {
        return traceId;
    }

    public JsonElement details() {
        return details;
    }

    public boolean unauthorized() {
        return statusCode == 401;
    }

    public boolean rateLimited() {
        return statusCode == 429;
    }

    public String userMessage() {
        StringBuilder builder = new StringBuilder();
        builder.append(getMessage());
        if (errorCode != null && !errorCode.isBlank() && !getMessage().contains(errorCode)) {
            builder.append(" [").append(errorCode).append(']');
        }
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            builder.append(" (retry in ").append(retryAfterSeconds).append("s)");
        }
        if (traceId != null && !traceId.isBlank()) {
            builder.append(" (trace ").append(traceId).append(')');
        }
        return builder.toString();
    }

    public static GmlApiException fromResponse(int status, String body, Map<String, List<String>> headers) {
        String message = null;
        String errorCode = null;
        Integer retryAfter = null;
        String traceId = null;
        JsonElement details = null;
        int effectiveStatus = status;
        try {
            JsonElement element = com.google.gson.JsonParser.parseString(body);
            if (element.isJsonObject()) {
                JsonObject object = element.getAsJsonObject();
                if (object.has("statusCode") && object.get("statusCode").isJsonPrimitive()) {
                    try {
                        int innerStatus = object.get("statusCode").getAsInt();
                        if (innerStatus >= 400 && innerStatus <= 599) {
                            effectiveStatus = innerStatus;
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                errorCode = string(object, "errorCode");
                message = string(object, "message");
                if (message == null) {
                    message = string(object, "errorMessage");
                }
                if (errorCode == null) {
                    errorCode = string(object, "error");
                }
                if (errorCode == null) {
                    errorCode = string(object, "status");
                }
                if (object.has("retryAfterSeconds") && object.get("retryAfterSeconds").isJsonPrimitive()) {
                    try {
                        retryAfter = object.get("retryAfterSeconds").getAsInt();
                    } catch (RuntimeException ignored) {
                    }
                }
                traceId = string(object, "traceId");
                details = object.get("details");
            }
        } catch (RuntimeException ignored) {
        }
        if (retryAfter == null && headers != null) {
            long millis = RetryPolicy.parseRetryAfterMs(header(headers, "Retry-After"));
            if (millis >= 0) {
                retryAfter = (int) Math.min(Integer.MAX_VALUE, Math.max(0, millis / 1000L));
            }
        }
        if (message == null || message.isBlank()) {
            message = "GML request failed with HTTP " + status;
        }
        return new GmlApiException(effectiveStatus, errorCode == null
                ? RetryPolicy.summarize(effectiveStatus) : errorCode,
                Redactor.text(message), retryAfter, traceId, details);
    }

    private static String header(Map<String, List<String>> headers, String name) {
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name) && !entry.getValue().isEmpty()) {
                return entry.getValue().get(0);
            }
        }
        return null;
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }
}
